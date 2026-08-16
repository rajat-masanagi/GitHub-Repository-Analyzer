package dev.repoatlas.analyzer.api;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public final class ApiModels {
    private ApiModels() {
    }

    public record CreateAnalysisRequest(
            @NotBlank(message = "Repository URL is required")
            @Size(max = 300, message = "Repository URL is too long")
            String repositoryUrl) {
    }

    public record CreateAnalysisResponse(String analysisId, JobStatus status) {
    }

    public enum JobStatus {
        QUEUED, FETCHING, INDEXING, SUMMARIZING, COMPLETED, FAILED
    }

    public record AnalysisJobResponse(
            String analysisId,
            JobStatus status,
            int progress,
            String message,
            AnalysisResult result,
            ApiError error) {
    }

    public record ApiError(String code, String message, Instant timestamp) {
        public static ApiError of(String code, String message) {
            return new ApiError(code, message, Instant.now());
        }
    }

    public record AnalysisResult(
            RepositorySummary repository,
            String overview,
            List<Feature> features,
            List<FolderInsight> importantFolders,
            List<Technology> technologies,
            List<EntryPoint> entryPoints,
            List<String> setupSteps,
            List<TreeNode> tree,
            List<LanguageStat> languages,
            Architecture architecture,
            AnalysisMetrics metrics,
            List<String> limitations,
            List<String> evidencePaths,
            Instant analyzedAt) {
    }

    public record RepositorySummary(
            String owner,
            String name,
            String fullName,
            String description,
            String repositoryUrl,
            String defaultBranch,
            String commitSha,
            int stars,
            int forks,
            int openIssues,
            String license,
            Instant updatedAt) {
    }

    public record Feature(String title, String description, List<String> sources) {
    }

    public record FolderInsight(String path, String explanation) {
    }

    public record Technology(String name, String purpose, List<String> sources) {
    }

    public record EntryPoint(String path, String explanation) {
    }

    public record TreeNode(String name, String path, String type, List<TreeNode> children) {
    }

    public record LanguageStat(String name, long bytes, double percentage) {
    }

    public record Architecture(List<ArchitectureNode> nodes, List<ArchitectureEdge> edges) {
    }

    public record ArchitectureNode(
            String id, String label, String type, String description, List<String> sources) {
    }

    public record ArchitectureEdge(String source, String target, String label) {
    }

    public record AnalysisMetrics(
            int filesAnalyzed,
            int filesSkipped,
            long bytesAnalyzed,
            Map<String, Integer> skippedByReason) {
    }

    public record ChatRequest(
            @NotBlank(message = "Question is required")
            @Size(max = 2000, message = "Question must be at most 2,000 characters")
            String question,
            @Size(max = 4, message = "At most four history messages are accepted")
            List<@Valid ChatMessage> history) {
    }

    public record ChatMessage(
            @NotBlank @Size(max = 20) String role,
            @NotBlank @Size(max = 4000) String content) {
    }

    public record ChatResponse(String answer, List<Citation> citations) {
    }

    public record Citation(String path, String url) {
    }

    public record AiNarrative(
            String overview,
            List<Feature> features,
            List<FolderInsight> importantFolders,
            List<Technology> technologies,
            List<EntryPoint> entryPoints,
            List<String> setupSteps,
            List<ArchitectureNode> architectureNodes,
            List<ArchitectureEdge> architectureEdges,
            List<String> limitations,
            List<String> evidencePaths) {
    }
}
