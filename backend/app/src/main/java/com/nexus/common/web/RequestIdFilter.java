package com.nexus.common.web;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.servlet.HandlerMapping;

/** Adds a safe correlation ID to every request and response. */
public class RequestIdFilter extends OncePerRequestFilter {

    private static final Logger LOGGER = LoggerFactory.getLogger(RequestIdFilter.class);
    public static final String HEADER_NAME = "X-Request-Id";
    public static final String ATTRIBUTE_NAME = RequestIdFilter.class.getName() + ".requestId";
    private static final String MDC_KEY = "requestId";

    @Override
    protected void doFilterInternal(
            HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        String requestId = resolveRequestId(request.getHeader(HEADER_NAME));
        request.setAttribute(ATTRIBUTE_NAME, requestId);
        response.setHeader(HEADER_NAME, requestId);
        long startedAt = System.nanoTime();

        try (MDC.MDCCloseable ignored = MDC.putCloseable(MDC_KEY, requestId)) {
            filterChain.doFilter(request, response);
        } finally {
            long durationMilliseconds = (System.nanoTime() - startedAt) / 1_000_000;
            // API.md §13.1: method, path template, status, duration, request ID, user ID — never
            // query strings (search text), bodies, cookies or emails.
            LOGGER.info(
                    "request_completed method={} path={} status={} durationMs={} userId={}",
                    request.getMethod(),
                    pathTemplate(request),
                    response.getStatus(),
                    durationMilliseconds,
                    userId());
        }
    }

    /** The matched route pattern, e.g. {@code /api/admin/edges/{id}/block}; {@code -} when none matched. */
    static String pathTemplate(HttpServletRequest request) {
        Object pattern = request.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE);
        if (pattern instanceof String template) {
            return template;
        }
        String uri = request.getRequestURI();
        // Fixed, ID-free paths (health, docs) are safe to log as they are.
        return uri.startsWith("/actuator/") || uri.startsWith("/v3/api-docs") || "/ws".equals(uri) ? uri : "-";
    }

    private static String userId() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || authentication instanceof AnonymousAuthenticationToken
                || !authentication.isAuthenticated()) {
            return "-";
        }
        return authentication.getName();
    }

    public static String getRequestId(HttpServletRequest request) {
        Object requestId = request.getAttribute(ATTRIBUTE_NAME);
        return requestId instanceof String value ? value : "unknown";
    }

    private String resolveRequestId(String headerValue) {
        if (headerValue != null) {
            try {
                return UUID.fromString(headerValue).toString();
            } catch (IllegalArgumentException ignored) {
                // Ignore malformed client correlation IDs and issue a safe server-generated ID.
            }
        }
        return UUID.randomUUID().toString();
    }
}
