package dev.repoatlas.analyzer.api;

import java.io.IOException;
import java.util.concurrent.atomic.AtomicInteger;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

@Component
public class RateLimitFilter extends OncePerRequestFilter {
    private final int analysisLimit;
    private final int chatLimit;
    private final Cache<String, Window> windows = Caffeine.newBuilder().maximumSize(10_000).build();

    public RateLimitFilter(
            @Value("${app.analysis-limit-per-hour:10}") int analysisLimit,
            @Value("${app.chat-limit-per-hour:60}") int chatLimit) {
        this.analysisLimit = analysisLimit;
        this.chatLimit = chatLimit;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String path = request.getRequestURI();
        boolean post = "POST".equalsIgnoreCase(request.getMethod());
        boolean analysis = post && "/api/analyses".equals(path);
        boolean chat = post && path.matches("/api/analyses/[^/]+/chat");
        if (!analysis && !chat) {
            chain.doFilter(request, response);
            return;
        }

        int limit = analysis ? analysisLimit : chatLimit;
        String key = request.getRemoteAddr() + ":" + (analysis ? "analysis" : "chat");
        Window window = windows.get(key, ignored -> new Window());
        if (window == null || !window.tryAcquire(limit)) {
            response.setStatus(429);
            response.setContentType(MediaType.APPLICATION_JSON_VALUE);
            response.getWriter().write("""
                    {"code":"RATE_LIMITED","message":"Too many requests. Please try again later."}
                    """);
            return;
        }
        chain.doFilter(request, response);
    }

    private static final class Window {
        private volatile long startedAt = System.currentTimeMillis();
        private final AtomicInteger count = new AtomicInteger();

        private synchronized boolean tryAcquire(int limit) {
            long now = System.currentTimeMillis();
            if (now - startedAt >= 3_600_000) {
                startedAt = now;
                count.set(0);
            }
            return count.incrementAndGet() <= limit;
        }
    }
}
