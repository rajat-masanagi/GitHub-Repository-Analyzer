package dev.repoatlas.analyzer.ai;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;

import dev.repoatlas.analyzer.api.ApiModels;
import dev.repoatlas.analyzer.github.GithubRepositoryClient;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class RepositoryAiServiceTest {

    @Test
    void indexingContinuesWhenOldVectorCleanupIsUnavailable() {
        VectorStore vectorStore = mock(VectorStore.class);
        doThrow(new RuntimeException("delete by filter unavailable"))
                .when(vectorStore).delete(org.mockito.ArgumentMatchers.any(org.springframework.ai.vectorstore.filter.Filter.Expression.class));
        ChatClient.Builder builder = mock(ChatClient.Builder.class);
        when(builder.build()).thenReturn(mock(ChatClient.class));
        RepositoryAiService service = new RepositoryAiService(builder, vectorStore, "repo-atlas", 10_000);

        var ref = new GithubRepositoryClient.RepositoryRef("owner", "repo", "owner/repo", "https://github.com/owner/repo");
        var repository = new ApiModels.RepositorySummary("owner", "repo", "owner/repo", "", ref.canonicalUrl(),
                "main", "abc123", 0, 0, 0, "MIT", Instant.now());
        var source = new GithubRepositoryClient.SourceFile("README.md", "markdown", "Repository overview", 19);
        var data = new GithubRepositoryClient.RepositoryData(ref, repository, "abc123", List.of(), List.of(source), Map.of(),
                new ApiModels.AnalysisMetrics(1, 0, source.content().length(), Map.of()));

        service.replaceRepositoryIndex(data);

        verify(vectorStore).add(org.mockito.ArgumentMatchers.argThat(documents -> documents.size() == 1
                && "README.md".equals(documents.getFirst().getMetadata().get("path"))));
    }

    @Test
    void chatSearchAlwaysScopesRetrievalToRepositoryAndCommit() {
        VectorStore vectorStore = mock(VectorStore.class);
        when(vectorStore.similaritySearch(org.mockito.ArgumentMatchers.any(SearchRequest.class))).thenReturn(List.of());
        ChatClient.Builder builder = mock(ChatClient.Builder.class);
        when(builder.build()).thenReturn(mock(ChatClient.class));
        RepositoryAiService service = new RepositoryAiService(builder, vectorStore, "repo-atlas", 10_000);

        var ref = new GithubRepositoryClient.RepositoryRef("owner", "repo", "owner/repo", "https://github.com/owner/repo");
        var repository = new ApiModels.RepositorySummary("owner", "repo", "owner/repo", "", ref.canonicalUrl(),
                "main", "abc123", 0, 0, 0, "MIT", Instant.now());
        var data = new GithubRepositoryClient.RepositoryData(ref, repository, "abc123", List.of(), List.of(), Map.of(),
                new ApiModels.AnalysisMetrics(0, 0, 0, Map.of()));
        var result = new ApiModels.AnalysisResult(repository, "Overview", List.of(), List.of(), List.of(), List.of(),
                List.of(), List.of(), List.of(), new ApiModels.Architecture(List.of(), List.of()),
                data.metrics(), List.of(), List.of(), Instant.now());

        var response = service.chat(data, result, new ApiModels.ChatRequest("Where is the entry point?", List.of()));

        ArgumentCaptor<SearchRequest> request = ArgumentCaptor.forClass(SearchRequest.class);
        verify(vectorStore).similaritySearch(request.capture());
        assertThat(request.getValue().getFilterExpression().toString()).contains("repoKey", "owner/repo", "commitSha", "abc123");
        assertThat(response.citations()).isEmpty();
        assertThat(response.answer()).contains("enough evidence");
    }
}
