package dev.repoatlas.analyzer.analysis;

import java.util.LinkedHashMap;
import java.util.List;

import org.junit.jupiter.api.Test;

import dev.repoatlas.analyzer.api.ApiModels;
import dev.repoatlas.analyzer.github.GithubRepositoryClient;

import static org.assertj.core.api.Assertions.assertThat;

class RepositoryAnalysisServiceTest {

    @Test
    void buildsFoldersBeforeFilesInNestedTree() {
        var tree = RepositoryAnalysisService.buildTree(List.of(
                new GithubRepositoryClient.FlatTreeEntry("README.md", "file", 100),
                new GithubRepositoryClient.FlatTreeEntry("src", "folder", 0),
                new GithubRepositoryClient.FlatTreeEntry("src/main", "folder", 0),
                new GithubRepositoryClient.FlatTreeEntry("src/main/App.java", "file", 200)));

        assertThat(tree).extracting(ApiModels.TreeNode::name).containsExactly("src", "README.md");
        assertThat(tree.getFirst().children()).extracting(ApiModels.TreeNode::name).containsExactly("main");
        assertThat(tree.getFirst().children().getFirst().children())
                .extracting(ApiModels.TreeNode::path).containsExactly("src/main/App.java");
    }

    @Test
    void calculatesLanguagePercentagesFromGithubByteTotals() {
        LinkedHashMap<String, Long> bytes = new LinkedHashMap<>();
        bytes.put("Java", 750L);
        bytes.put("TypeScript", 250L);

        var stats = RepositoryAnalysisService.languageStats(bytes);

        assertThat(stats).extracting(ApiModels.LanguageStat::name).containsExactly("Java", "TypeScript");
        assertThat(stats).extracting(ApiModels.LanguageStat::percentage).containsExactly(75.0, 25.0);
    }
}
