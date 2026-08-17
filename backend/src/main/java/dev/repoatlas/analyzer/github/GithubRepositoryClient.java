package dev.repoatlas.analyzer.github;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutionException;
import java.util.function.Supplier;

import tools.jackson.databind.JsonNode;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatusCode;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.util.UriComponentsBuilder;

import dev.repoatlas.analyzer.api.ApiException;
import dev.repoatlas.analyzer.api.ApiModels;

@Component
public class GithubRepositoryClient {
    private static final Set<String> IGNORED_SEGMENTS = Set.of(
            ".git", ".idea", ".vscode", "node_modules", "vendor", "vendors", "target", "build",
            "dist", "out", "coverage", ".next", ".nuxt", ".cache", "generated", "tmp", "temp");
    private static final Set<String> LOCK_FILES = Set.of(
            "package-lock.json", "yarn.lock", "pnpm-lock.yaml", "bun.lockb", "composer.lock",
            "cargo.lock", "poetry.lock", "pipfile.lock", "gradle.lockfile");
    private static final Set<String> TEXT_EXTENSIONS = Set.of(
            "java", "kt", "kts", "groovy", "js", "jsx", "ts", "tsx", "mjs", "cjs", "py", "rb",
            "go", "rs", "c", "h", "cpp", "hpp", "cs", "php", "swift", "scala", "clj", "ex", "exs",
            "html", "css", "scss", "sass", "less", "vue", "svelte", "sql", "graphql", "gql", "proto",
            "md", "mdx", "txt", "rst", "adoc", "json", "jsonc", "yaml", "yml", "toml", "xml",
            "properties", "conf", "config", "ini", "env.example", "sh", "bash", "zsh", "ps1", "bat",
            "cmd", "dockerfile", "gradle", "tf", "hcl");
    private static final Set<String> SPECIAL_TEXT_FILES = Set.of(
            "dockerfile", "makefile", "gemfile", "rakefile", "procfile", "jenkinsfile", "readme",
            "license", "notice", ".gitignore", ".dockerignore", ".editorconfig");

    private final RestClient api;
    private final RestClient raw;
    private final int maxFiles;
    private final int maxFileBytes;
    private final int maxTotalBytes;
    private final int maxTreeNodes;
    private final int downloadThreads;
    private final Executor downloadExecutor;

    public GithubRepositoryClient(
            @Qualifier("githubRestClient") RestClient api,
            @Qualifier("rawGithubRestClient") RestClient raw,
            @Value("${app.ingestion.max-files:50}") int maxFiles,
            @Value("${app.ingestion.max-file-bytes:65536}") int maxFileBytes,
            @Value("${app.ingestion.max-total-bytes:524288}") int maxTotalBytes,
            @Value("${app.ingestion.max-tree-nodes:1000}") int maxTreeNodes,
            @Value("${app.concurrency.repository-downloads:6}") int downloadThreads,
            @Qualifier("repositoryDownloadExecutor") Executor downloadExecutor) {
        this.api = api;
        this.raw = raw;
        this.maxFiles = maxFiles;
        this.maxFileBytes = maxFileBytes;
        this.maxTotalBytes = maxTotalBytes;
        this.maxTreeNodes = maxTreeNodes;
        if (downloadThreads < 1) {
            throw new IllegalArgumentException("Repository download thread count must be at least one");
        }
        this.downloadThreads = downloadThreads;
        this.downloadExecutor = downloadExecutor;
    }

    public RepositoryRef normalize(String repositoryUrl) {
        try {
            URI uri = URI.create(repositoryUrl.strip());
            if (!"https".equalsIgnoreCase(uri.getScheme()) || !"github.com".equalsIgnoreCase(uri.getHost())
                    || uri.getPort() != -1 || uri.getUserInfo() != null
                    || uri.getQuery() != null || uri.getFragment() != null) {
                throw invalidUrl();
            }
            String path = uri.getPath();
            if (path == null) {
                throw invalidUrl();
            }
            String[] segments = path.replaceAll("^/+|/+$", "").split("/");
            if (segments.length != 2 || !segments[0].matches("[A-Za-z0-9_.-]+")
                    || !segments[1].matches("[A-Za-z0-9_.-]+")) {
                throw invalidUrl();
            }
            String repository = segments[1].replaceFirst("(?i)\\.git$", "");
            if (repository.isBlank()) {
                throw invalidUrl();
            }
            String owner = segments[0];
            return new RepositoryRef(owner, repository,
                    owner.toLowerCase(Locale.ROOT) + "/" + repository.toLowerCase(Locale.ROOT),
                    "https://github.com/" + owner + "/" + repository);
        }
        catch (ApiException exception) {
            throw exception;
        }
        catch (IllegalArgumentException exception) {
            throw invalidUrl();
        }
    }

    public RepositoryData load(RepositoryRef ref) {
        JsonNode repository = getJson("/repos/{owner}/{repo}", ref.owner(), ref.repository());
        String branch = requiredText(repository, "default_branch");
        JsonNode commit = getJson("/repos/{owner}/{repo}/commits/{branch}", ref.owner(), ref.repository(), branch);
        String commitSha = requiredText(commit, "sha");
        String treeSha = commit.path("commit").path("tree").path("sha").asText(commitSha);
        JsonNode treeResponse = getJson("/repos/{owner}/{repo}/git/trees/{sha}?recursive=1",
                ref.owner(), ref.repository(), treeSha);
        if (treeResponse.path("truncated").asBoolean(false)) {
            throw new ApiException(422, "REPOSITORY_TOO_LARGE",
                    "GitHub truncated this repository tree. This repository is too large for the portfolio analyzer.");
        }

        List<FlatTreeEntry> fullTree = new ArrayList<>();
        treeResponse.path("tree").forEach(node -> {
            String path = node.path("path").asText();
            String type = node.path("type").asText();
            long size = node.path("size").asLong(0);
            if (!path.isBlank() && ("blob".equals(type) || "tree".equals(type))) {
                fullTree.add(new FlatTreeEntry(path, "tree".equals(type) ? "folder" : "file", size));
            }
        });

        Map<String, Long> languageBytes = new LinkedHashMap<>();
        JsonNode languages = getJson("/repos/{owner}/{repo}/languages", ref.owner(), ref.repository());
        languages.forEachEntry((name, bytes) -> languageBytes.put(name, bytes.asLong()));

        Selection selection = selectFiles(fullTree);
        Map<String, Integer> skipped = new LinkedHashMap<>(selection.skippedByReason());
        List<SourceFile> files = new ArrayList<>();
        int totalBytes = 0;
        int candidateIndex = 0;
        while (candidateIndex < selection.candidates().size()) {
            if (files.size() >= maxFiles) {
                for (; candidateIndex < selection.candidates().size(); candidateIndex++) {
                    increment(skipped, "file limit");
                }
                break;
            }

            List<FlatTreeEntry> wave = new ArrayList<>(downloadThreads);
            long projectedBytes = totalBytes;
            while (candidateIndex < selection.candidates().size()
                    && wave.size() < downloadThreads
                    && files.size() + wave.size() < maxFiles) {
                FlatTreeEntry candidate = selection.candidates().get(candidateIndex);
                if (projectedBytes + candidate.size() > maxTotalBytes) {
                    if (!wave.isEmpty()) {
                        break;
                    }
                    increment(skipped, "total byte limit");
                    candidateIndex++;
                    continue;
                }
                wave.add(candidate);
                projectedBytes += candidate.size();
                candidateIndex++;
            }
            if (wave.isEmpty()) {
                continue;
            }

            List<CompletableFuture<DownloadedFile>> downloads = wave.stream()
                    .map(candidate -> CompletableFuture.supplyAsync(
                            () -> new DownloadedFile(candidate, getRaw(ref, commitSha, candidate.path())),
                            downloadExecutor))
                    .toList();
            try {
                for (CompletableFuture<DownloadedFile> download : downloads) {
                    DownloadedFile downloaded = download.get();
                FlatTreeEntry candidate = downloaded.candidate();
                byte[] content = downloaded.content();
                    if (content.length > maxFileBytes) {
                        increment(skipped, "oversized or empty file");
                        continue;
                    }
                    if (totalBytes + content.length > maxTotalBytes) {
                        increment(skipped, "total byte limit");
                        continue;
                    }
                    if (!isProbablyText(content)) {
                        increment(skipped, "binary or invalid text");
                        continue;
                    }
                    String text = new String(content, StandardCharsets.UTF_8);
                    files.add(new SourceFile(candidate.path(), languageFor(candidate.path()), text, content.length));
                    totalBytes += content.length;
                }
            }
            catch (InterruptedException exception) {
                downloads.forEach(future -> future.cancel(true));
                Thread.currentThread().interrupt();
                throw new ApiException(503, "UPSTREAM_UNAVAILABLE", "Repository analysis was interrupted.");
            }
            catch (ExecutionException exception) {
                downloads.forEach(future -> future.cancel(true));
                Throwable cause = exception.getCause();
                if (cause instanceof RuntimeException runtime) {
                    throw runtime;
                }
                throw new ApiException(502, "GITHUB_UNAVAILABLE", "GitHub could not be reached. Please try again.");
            }
        }

        List<FlatTreeEntry> displayTree = fullTree.stream()
                .filter(entry -> !isIgnored(entry.path()))
                .limit(maxTreeNodes)
                .toList();
        if (fullTree.stream().filter(entry -> !isIgnored(entry.path())).count() > maxTreeNodes) {
            increment(skipped, "tree display limit");
        }

        ApiModels.RepositorySummary summary = new ApiModels.RepositorySummary(
                ref.owner(), ref.repository(), repository.path("full_name").asText(ref.key()),
                nullableText(repository, "description"), ref.canonicalUrl(), branch, commitSha,
                repository.path("stargazers_count").asInt(), repository.path("forks_count").asInt(),
                repository.path("open_issues_count").asInt(),
                repository.path("license").path("spdx_id").asText("Unspecified"),
                parseInstant(repository.path("updated_at").asText()));

        int skippedCount = skipped.values().stream().mapToInt(Integer::intValue).sum();
        return new RepositoryData(ref, summary, commitSha, displayTree, files, languageBytes,
                new ApiModels.AnalysisMetrics(files.size(), skippedCount, totalBytes, Map.copyOf(skipped)));
    }

    Selection selectFiles(List<FlatTreeEntry> tree) {
        Map<String, Integer> skipped = new LinkedHashMap<>();
        List<FlatTreeEntry> candidates = new ArrayList<>();
        for (FlatTreeEntry entry : tree) {
            if (!"file".equals(entry.type())) {
                continue;
            }
            if (isIgnored(entry.path())) {
                increment(skipped, "ignored generated or dependency path");
            }
            else if (LOCK_FILES.contains(fileName(entry.path()).toLowerCase(Locale.ROOT))) {
                increment(skipped, "lock file");
            }
            else if (entry.size() <= 0 || entry.size() > maxFileBytes) {
                increment(skipped, "oversized or empty file");
            }
            else if (!isEligibleTextPath(entry.path())) {
                increment(skipped, "unsupported file type");
            }
            else {
                candidates.add(entry);
            }
        }
        candidates.sort(Comparator.comparingInt((FlatTreeEntry entry) -> priority(entry.path()))
                .thenComparingInt(entry -> depth(entry.path()))
                .thenComparingLong(FlatTreeEntry::size)
                .thenComparing(FlatTreeEntry::path));
        return new Selection(List.copyOf(candidates), Map.copyOf(skipped));
    }

    private JsonNode getJson(String uri, Object... variables) {
        return withRetry(() -> api.get().uri(uri, variables).retrieve().body(JsonNode.class));
    }

    private byte[] getRaw(RepositoryRef ref, String commitSha, String path) {
        UriComponentsBuilder builder = UriComponentsBuilder.fromUriString("https://raw.githubusercontent.com")
                .pathSegment(ref.owner(), ref.repository(), commitSha);
        for (String segment : path.split("/")) {
            builder.pathSegment(segment);
        }
        URI uri = builder.build().encode().toUri();
        return withRetry(() -> raw.get().uri(uri).retrieve().body(byte[].class));
    }

    private <T> T withRetry(Supplier<T> request) {
        try {
            return request.get();
        }
        catch (RestClientResponseException first) {
            if (isTransient(first.getStatusCode())) {
                try {
                    Thread.sleep(250);
                    return request.get();
                }
                catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    throw new ApiException(503, "UPSTREAM_UNAVAILABLE", "Repository analysis was interrupted.");
                }
                catch (RestClientResponseException second) {
                    throw translate(second);
                }
            }
            throw translate(first);
        }
        catch (RestClientException first) {
            try {
                Thread.sleep(250);
                return request.get();
            }
            catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                throw new ApiException(503, "UPSTREAM_UNAVAILABLE", "Repository analysis was interrupted.");
            }
            catch (RestClientException second) {
                throw new ApiException(502, "GITHUB_UNAVAILABLE", "GitHub could not be reached. Please try again.");
            }
        }
    }

    private ApiException translate(RestClientResponseException exception) {
        int status = exception.getStatusCode().value();
        if (status == 404) {
            return new ApiException(404, "REPOSITORY_NOT_FOUND",
                    "The public repository could not be found. Check the URL and repository visibility.");
        }
        String remaining = exception.getResponseHeaders() == null
                ? null : exception.getResponseHeaders().getFirst("X-RateLimit-Remaining");
        if (status == 429 || "0".equals(remaining)) {
            return new ApiException(429, "GITHUB_RATE_LIMITED",
                    "GitHub's API rate limit was reached. Configure a server-side GitHub token or try later.");
        }
        if (status == 403) {
            return new ApiException(403, "GITHUB_FORBIDDEN",
                    "GitHub rejected this request. Check that GITHUB_TOKEN is loaded and has read access to the repository.");
        }
        return new ApiException(502, "GITHUB_UNAVAILABLE", "GitHub could not be reached. Please try again.");
    }

    private static boolean isTransient(HttpStatusCode status) {
        return status.value() == 429 || status.is5xxServerError();
    }

    private static boolean isProbablyText(byte[] bytes) {
        int suspicious = 0;
        for (byte value : bytes) {
            int unsigned = value & 0xff;
            if (unsigned == 0) {
                return false;
            }
            if (unsigned < 9 || (unsigned > 13 && unsigned < 32)) {
                suspicious++;
            }
        }
        return bytes.length == 0 || suspicious * 100 / bytes.length < 2;
    }

    private static boolean isIgnored(String path) {
        for (String segment : path.toLowerCase(Locale.ROOT).split("/")) {
            if (IGNORED_SEGMENTS.contains(segment)) {
                return true;
            }
        }
        return false;
    }

    private static boolean isEligibleTextPath(String path) {
        String name = fileName(path).toLowerCase(Locale.ROOT);
        if (SPECIAL_TEXT_FILES.contains(name) || name.startsWith("readme.") || name.startsWith("license.")) {
            return true;
        }
        int dot = name.lastIndexOf('.');
        return dot >= 0 && TEXT_EXTENSIONS.contains(name.substring(dot + 1));
    }

    private static int priority(String path) {
        String lower = path.toLowerCase(Locale.ROOT);
        String name = fileName(lower);
        if (name.startsWith("readme") || name.equals("package.json") || name.equals("pom.xml")
                || name.equals("build.gradle") || name.equals("build.gradle.kts") || name.equals("cargo.toml")
                || name.equals("go.mod") || name.equals("pyproject.toml") || name.equals("requirements.txt")) {
            return 0;
        }
        if (name.contains("application") || name.contains("config") || name.contains("dockerfile")
                || lower.startsWith(".github/workflows/")) {
            return 1;
        }
        if (name.matches("(main|app|index|server|program|application)\\.[^.]+")
                || lower.contains("controller") || lower.contains("route")) {
            return 2;
        }
        if (depth(path) <= 3) {
            return 3;
        }
        return 4;
    }

    private static String languageFor(String path) {
        String name = fileName(path);
        int dot = name.lastIndexOf('.');
        return dot < 0 ? name : name.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    private static String fileName(String path) {
        int slash = path.lastIndexOf('/');
        return slash < 0 ? path : path.substring(slash + 1);
    }

    private static int depth(String path) {
        return (int) path.chars().filter(character -> character == '/').count();
    }

    private static String requiredText(JsonNode node, String field) {
        String value = node.path(field).asText();
        if (value.isBlank()) {
            throw new ApiException(502, "INVALID_GITHUB_RESPONSE", "GitHub returned an incomplete response.");
        }
        return value;
    }

    private static String nullableText(JsonNode node, String field) {
        JsonNode value = node.path(field);
        return value.isNull() || value.isMissingNode() ? "" : value.asText("");
    }

    private static Instant parseInstant(String value) {
        try {
            return Instant.parse(value);
        }
        catch (Exception ignored) {
            return Instant.EPOCH;
        }
    }

    private static void increment(Map<String, Integer> values, String key) {
        values.merge(key, 1, Integer::sum);
    }

    private static ApiException invalidUrl() {
        return new ApiException(400, "INVALID_REPOSITORY_URL",
                "Enter a repository URL in the form https://github.com/owner/repository.");
    }

    public record RepositoryRef(String owner, String repository, String key, String canonicalUrl) {
    }

    public record FlatTreeEntry(String path, String type, long size) {
    }

    public record SourceFile(String path, String language, String content, int bytes) {
    }

    private record DownloadedFile(FlatTreeEntry candidate, byte[] content) {
    }

    public record RepositoryData(
            RepositoryRef ref,
            ApiModels.RepositorySummary summary,
            String commitSha,
            List<FlatTreeEntry> tree,
            List<SourceFile> files,
            Map<String, Long> languageBytes,
            ApiModels.AnalysisMetrics metrics) {
    }

    record Selection(List<FlatTreeEntry> candidates, Map<String, Integer> skippedByReason) {
    }
}
