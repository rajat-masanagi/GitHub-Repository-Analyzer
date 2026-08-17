package dev.repoatlas.analyzer.github;

import java.util.List;

import org.junit.jupiter.api.Test;

import dev.repoatlas.analyzer.api.ApiException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class GithubRepositoryClientTest {
    private final GithubRepositoryClient client =
            new GithubRepositoryClient(null, null, 3, 1_000, 2_000, 100, 6, Runnable::run);

    @Test
    void normalizesCanonicalRepositoryUrls() {
        var ref = client.normalize("https://github.com/Spring-Projects/spring-petclinic.git/");

        assertThat(ref.owner()).isEqualTo("Spring-Projects");
        assertThat(ref.repository()).isEqualTo("spring-petclinic");
        assertThat(ref.key()).isEqualTo("spring-projects/spring-petclinic");
        assertThat(ref.canonicalUrl()).isEqualTo("https://github.com/Spring-Projects/spring-petclinic");
    }

    @Test
    void rejectsNonRepositoryAndNonGithubUrls() {
        assertThatThrownBy(() -> client.normalize("http://github.com/owner/repo"))
                .isInstanceOf(ApiException.class).hasMessageContaining("https://github.com");
        assertThatThrownBy(() -> client.normalize("https://example.com/owner/repo"))
                .isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> client.normalize("https://github.com/owner/repo/tree/main"))
                .isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> client.normalize("https://someone@github.com/owner/repo"))
                .isInstanceOf(ApiException.class);
    }

    @Test
    void prioritizesUsefulFilesAndAccountsForSkippedEntries() {
        var selection = client.selectFiles(List.of(
                new GithubRepositoryClient.FlatTreeEntry("src/deep/Service.java", "file", 400),
                new GithubRepositoryClient.FlatTreeEntry("README.md", "file", 500),
                new GithubRepositoryClient.FlatTreeEntry("pom.xml", "file", 600),
                new GithubRepositoryClient.FlatTreeEntry("node_modules/lib/index.js", "file", 100),
                new GithubRepositoryClient.FlatTreeEntry("package-lock.json", "file", 900),
                new GithubRepositoryClient.FlatTreeEntry("assets/logo.png", "file", 100),
                new GithubRepositoryClient.FlatTreeEntry("huge.java", "file", 2_000)));

        assertThat(selection.candidates()).extracting(GithubRepositoryClient.FlatTreeEntry::path)
                .containsExactly("README.md", "pom.xml", "src/deep/Service.java");
        assertThat(selection.skippedByReason())
                .containsEntry("ignored generated or dependency path", 1)
                .containsEntry("lock file", 1)
                .containsEntry("unsupported file type", 1)
                .containsEntry("oversized or empty file", 1);
    }
}
