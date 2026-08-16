package dev.repoatlas.analyzer.api;

import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import dev.repoatlas.analyzer.analysis.RepositoryAnalysisService;

@RestController
@RequestMapping("/api/analyses")
public class AnalysisController {
    private final RepositoryAnalysisService analyses;

    public AnalysisController(RepositoryAnalysisService analyses) {
        this.analyses = analyses;
    }

    @PostMapping
    public ResponseEntity<ApiModels.CreateAnalysisResponse> create(
            @Valid @RequestBody ApiModels.CreateAnalysisRequest request) {
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(analyses.submit(request.repositoryUrl()));
    }

    @GetMapping("/{analysisId}")
    public ApiModels.AnalysisJobResponse get(@PathVariable String analysisId) {
        return analyses.get(analysisId);
    }

    @PostMapping("/{analysisId}/chat")
    public ApiModels.ChatResponse chat(
            @PathVariable String analysisId,
            @Valid @RequestBody ApiModels.ChatRequest request) {
        return analyses.chat(analysisId, request);
    }
}
