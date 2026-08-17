package dev.repoatlas.analyzer.config;

import java.time.Duration;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Executor;

import tools.jackson.databind.JsonNode;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration(proxyBeanMethods = false)
public class AppConfiguration {

    @Bean
    RestClient githubRestClient(RestClient.Builder builder, @Value("${app.github-token:}") String token) {
        RestClient.Builder configured = builder.baseUrl("https://api.github.com")
                .defaultHeader("Accept", "application/vnd.github+json")
                .defaultHeader("X-GitHub-Api-Version", "2026-03-10")
                .defaultHeader("User-Agent", "RepoAtlas-Portfolio-MVP");
        if (!token.isBlank()) {
            configured.defaultHeader("Authorization", "Bearer " + token);
        }
        return configured.build();
    }

    @Bean
    RestClient rawGithubRestClient(RestClient.Builder builder) {
        return builder.baseUrl("https://raw.githubusercontent.com")
                .defaultHeader("User-Agent", "RepoAtlas-Portfolio-MVP")
                .build();
    }

    @Bean("analysisExecutor")
    Executor analysisExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(2);
        executor.setMaxPoolSize(4);
        executor.setQueueCapacity(20);
        executor.setThreadNamePrefix("repository-analysis-");
        executor.setAwaitTerminationSeconds((int) Duration.ofSeconds(10).toSeconds());
        executor.initialize();
        return executor;
    }

    @Bean("repositoryDownloadExecutor")
    Executor repositoryDownloadExecutor(
            @Value("${app.concurrency.repository-downloads:6}") int threads) {
        return boundedExecutor(threads, 100, "repository-download-");
    }

    @Bean("localAiExecutor")
    Executor localAiExecutor(@Value("${app.concurrency.local-ai:2}") int threads) {
        return boundedExecutor(threads, 100, "local-ai-");
    }

    private static Executor boundedExecutor(int threads, int queueCapacity, String prefix) {
        if (threads < 1) {
            throw new IllegalArgumentException("Executor thread count must be at least one");
        }
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(threads);
        executor.setMaxPoolSize(threads);
        executor.setQueueCapacity(queueCapacity);
        executor.setThreadNamePrefix(prefix);
        executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.setAwaitTerminationSeconds((int) Duration.ofSeconds(10).toSeconds());
        executor.initialize();
        return executor;
    }

    @Bean
    @ConditionalOnProperty(name = "spring.ai.model.chat", havingValue = "ollama")
    ApplicationRunner ollamaReadinessCheck(
            RestClient.Builder builder,
            @Value("${spring.ai.ollama.base-url:http://localhost:11434}") String baseUrl,
            @Value("${spring.ai.ollama.chat.model:qwen2.5:3b-instruct}") String chatModel,
            @Value("${spring.ai.ollama.embedding.model:nomic-embed-text:v1.5}") String embeddingModel) {
        RestClient ollama = builder.baseUrl(baseUrl).build();
        return ignored -> {
            try {
                JsonNode response = ollama.get().uri("/api/tags").retrieve().body(JsonNode.class);
                Set<String> installed = new LinkedHashSet<>();
                if (response != null) {
                    response.path("models").forEach(model -> installed.add(model.path("name").asText()));
                }
                List<String> missing = java.util.stream.Stream.of(chatModel, embeddingModel)
                        .filter(model -> !installed.contains(model))
                        .distinct()
                        .toList();
                if (!missing.isEmpty()) {
                    throw new IllegalStateException("Required Ollama model(s) are missing: " + missing
                            + ". Install them with: ollama pull <model>");
                }
            }
            catch (RestClientException exception) {
                throw new IllegalStateException("Ollama is unavailable at " + baseUrl
                        + ". Start Ollama before launching the backend.", exception);
            }
        };
    }

    @Bean
    WebMvcConfigurer corsConfigurer(@Value("${app.allowed-origin:http://localhost:5173}") String origin) {
        return new WebMvcConfigurer() {
            @Override
            public void addCorsMappings(CorsRegistry registry) {
                registry.addMapping("/api/**")
                        .allowedOrigins(origin)
                        .allowedMethods("GET", "POST", "OPTIONS")
                        .allowedHeaders("Content-Type")
                        .maxAge(3600);
            }
        };
    }
}
