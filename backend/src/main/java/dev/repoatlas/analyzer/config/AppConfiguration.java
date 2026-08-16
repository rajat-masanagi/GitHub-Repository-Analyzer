package dev.repoatlas.analyzer.config;

import java.time.Duration;
import java.util.concurrent.Executor;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.web.client.RestClient;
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
