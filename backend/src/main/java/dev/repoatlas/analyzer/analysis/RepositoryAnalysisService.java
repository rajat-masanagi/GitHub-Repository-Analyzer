package dev.repoatlas.analyzer.analysis;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

import dev.repoatlas.analyzer.ai.RepositoryAiService;
import dev.repoatlas.analyzer.api.ApiException;
import dev.repoatlas.analyzer.api.ApiModels;
import dev.repoatlas.analyzer.github.GithubRepositoryClient;

@Service
public class RepositoryAnalysisService {
    private final GithubRepositoryClient github;
    private final RepositoryAiService ai;
    private final Executor executor;
    private final Cache<String, JobState> jobs = Caffeine.newBuilder()
            .maximumSize(200)
            .expireAfterAccess(Duration.ofHours(24))
            .build();
    private final Cache<String, CachedAnalysis> analyses = Caffeine.newBuilder()
            .maximumSize(100)
            .expireAfterAccess(Duration.ofHours(24))
            .build();
    private final Map<String, String> activeByRepository = new ConcurrentHashMap<>();

    public RepositoryAnalysisService(
            GithubRepositoryClient github,
            RepositoryAiService ai,
            @Qualifier("analysisExecutor") Executor executor) {
        this.github = github;
        this.ai = ai;
        this.executor = executor;
    }

    public ApiModels.CreateAnalysisResponse submit(String repositoryUrl) {
        GithubRepositoryClient.RepositoryRef ref = github.normalize(repositoryUrl);
        String activeId = activeByRepository.get(ref.key());
        if (activeId != null) {
            JobState active = jobs.getIfPresent(activeId);
            if (active != null && !active.terminal()) {
                return new ApiModels.CreateAnalysisResponse(activeId, active.status);
            }
        }

        String id = UUID.randomUUID().toString();
        JobState job = new JobState(id, ref);
        jobs.put(id, job);
        String winner = activeByRepository.putIfAbsent(ref.key(), id);
        if (winner != null) {
            JobState winnerJob = jobs.getIfPresent(winner);
            if (winnerJob != null && !winnerJob.terminal()) {
                jobs.invalidate(id);
                return new ApiModels.CreateAnalysisResponse(winner, winnerJob.status);
            }
            activeByRepository.put(ref.key(), id);
        }
        executor.execute(() -> run(job));
        return new ApiModels.CreateAnalysisResponse(id, ApiModels.JobStatus.QUEUED);
    }

    public ApiModels.AnalysisJobResponse get(String analysisId) {
        JobState job = jobs.getIfPresent(analysisId);
        if (job == null) {
            throw new ApiException(404, "ANALYSIS_NOT_FOUND",
                    "This analysis does not exist or has expired. Analyze the repository again.");
        }
        return job.snapshot();
    }

    public ApiModels.ChatResponse chat(String analysisId, ApiModels.ChatRequest request) {
        JobState job = jobs.getIfPresent(analysisId);
        if (job == null) {
            throw new ApiException(404, "ANALYSIS_NOT_FOUND",
                    "This analysis does not exist or has expired. Analyze the repository again.");
        }
        if (job.status != ApiModels.JobStatus.COMPLETED || job.result == null || job.data == null) {
            throw new ApiException(409, "ANALYSIS_NOT_READY", "Repository chat is available after analysis completes.");
        }
        return ai.chat(job.data, job.result, request);
    }

    private void run(JobState job) {
        try {
            job.update(ApiModels.JobStatus.FETCHING, 15, "Reading repository metadata and important files in parallel");
            GithubRepositoryClient.RepositoryData data = github.load(job.ref);
            job.data = data;
            String cacheKey = data.ref().key() + "@" + data.commitSha();
            CachedAnalysis cached = analyses.getIfPresent(cacheKey);
            if (cached != null) {
                job.data = cached.data;
                job.complete(cached.result, "Loaded the analysis for this commit from cache");
                return;
            }

            expireOlderCommits(data.ref().key(), data.commitSha(), job.id);
            job.update(ApiModels.JobStatus.INDEXING, 48, "Building the repository search index in parallel");
            ai.replaceRepositoryIndex(data);

            job.update(ApiModels.JobStatus.SUMMARIZING, 76, "Analyzing repository file groups with the local model");
            ApiModels.AiNarrative narrative = ai.analyze(data);
            ApiModels.AnalysisResult result = assemble(data, narrative);
            analyses.put(cacheKey, new CachedAnalysis(result, data));
            job.complete(result, "Repository analysis is ready");
        }
        catch (ApiException exception) {
            job.fail(exception.code(), exception.getMessage());
        }
        catch (RuntimeException exception) {
            job.fail("ANALYSIS_FAILED", "The repository could not be analyzed. Please try again.");
        }
        finally {
            activeByRepository.remove(job.ref.key(), job.id);
        }
    }

    private void expireOlderCommits(String repoKey, String currentSha, String currentJobId) {
        String prefix = repoKey + "@";
        analyses.asMap().keySet().removeIf(key -> key.startsWith(prefix) && !key.equals(prefix + currentSha));
        for (JobState existing : jobs.asMap().values()) {
            if (!existing.id.equals(currentJobId) && existing.ref.key().equals(repoKey)
                    && existing.data != null && !existing.data.commitSha().equals(currentSha)
                    && existing.status == ApiModels.JobStatus.COMPLETED) {
                existing.fail("ANALYSIS_EXPIRED", "A newer commit of this repository has been analyzed.");
            }
        }
    }

    private static ApiModels.AnalysisResult assemble(
            GithubRepositoryClient.RepositoryData data,
            ApiModels.AiNarrative narrative) {
        return new ApiModels.AnalysisResult(
                data.summary(), narrative.overview(), narrative.features(), narrative.importantFolders(),
                narrative.technologies(), narrative.entryPoints(), narrative.setupSteps(), buildTree(data.tree()),
                languageStats(data.languageBytes()),
                new ApiModels.Architecture(narrative.architectureNodes(), narrative.architectureEdges()),
                data.metrics(), narrative.limitations(), narrative.evidencePaths(), Instant.now());
    }

    static List<ApiModels.TreeNode> buildTree(List<GithubRepositoryClient.FlatTreeEntry> entries) {
        MutableTreeNode root = new MutableTreeNode("", "", "folder");
        for (GithubRepositoryClient.FlatTreeEntry entry : entries) {
            String[] segments = entry.path().split("/");
            MutableTreeNode current = root;
            StringBuilder path = new StringBuilder();
            for (int index = 0; index < segments.length; index++) {
                String segment = segments[index];
                if (!path.isEmpty()) {
                    path.append('/');
                }
                path.append(segment);
                boolean leaf = index == segments.length - 1;
                String type = leaf ? entry.type() : "folder";
                String fullPath = path.toString();
                current = current.children.computeIfAbsent(segment,
                        ignored -> new MutableTreeNode(segment, fullPath, type));
                if (leaf) {
                    current.type = type;
                }
            }
        }
        return root.children.values().stream()
                .sorted(MutableTreeNode.ORDER)
                .map(MutableTreeNode::immutable)
                .toList();
    }

    static List<ApiModels.LanguageStat> languageStats(Map<String, Long> languageBytes) {
        long total = languageBytes.values().stream().mapToLong(Long::longValue).sum();
        if (total == 0) {
            return List.of();
        }
        return languageBytes.entrySet().stream()
                .sorted(Map.Entry.<String, Long>comparingByValue().reversed())
                .map(entry -> new ApiModels.LanguageStat(entry.getKey(), entry.getValue(),
                        Math.round(entry.getValue() * 10_000.0 / total) / 100.0))
                .toList();
    }

    private static final class MutableTreeNode {
        private static final Comparator<MutableTreeNode> ORDER = Comparator
                .comparing((MutableTreeNode node) -> !"folder".equals(node.type))
                .thenComparing(node -> node.name.toLowerCase());
        private final String name;
        private final String path;
        private String type;
        private final Map<String, MutableTreeNode> children = new LinkedHashMap<>();

        private MutableTreeNode(String name, String path, String type) {
            this.name = name;
            this.path = path;
            this.type = type;
        }

        private ApiModels.TreeNode immutable() {
            List<ApiModels.TreeNode> nested = children.values().stream().sorted(ORDER)
                    .map(MutableTreeNode::immutable).toList();
            return new ApiModels.TreeNode(name, path, type, nested);
        }
    }

    private record CachedAnalysis(ApiModels.AnalysisResult result, GithubRepositoryClient.RepositoryData data) {
    }

    private static final class JobState {
        private final String id;
        private final GithubRepositoryClient.RepositoryRef ref;
        private volatile ApiModels.JobStatus status = ApiModels.JobStatus.QUEUED;
        private volatile int progress = 2;
        private volatile String message = "Analysis queued";
        private volatile ApiModels.AnalysisResult result;
        private volatile GithubRepositoryClient.RepositoryData data;
        private volatile ApiModels.ApiError error;

        private JobState(String id, GithubRepositoryClient.RepositoryRef ref) {
            this.id = id;
            this.ref = ref;
        }

        private void update(ApiModels.JobStatus next, int nextProgress, String nextMessage) {
            status = next;
            progress = nextProgress;
            message = nextMessage;
        }

        private void complete(ApiModels.AnalysisResult completedResult, String completedMessage) {
            result = completedResult;
            error = null;
            update(ApiModels.JobStatus.COMPLETED, 100, completedMessage);
        }

        private void fail(String code, String failureMessage) {
            result = null;
            error = ApiModels.ApiError.of(code, failureMessage);
            update(ApiModels.JobStatus.FAILED, 100, failureMessage);
        }

        private boolean terminal() {
            return status == ApiModels.JobStatus.COMPLETED || status == ApiModels.JobStatus.FAILED;
        }

        private ApiModels.AnalysisJobResponse snapshot() {
            return new ApiModels.AnalysisJobResponse(id, status, progress, message, result, error);
        }
    }
}
