package com.nexus.config;

import com.nexus.auth.JwtService;
import com.nexus.auth.SessionAuthenticationFilter;
import com.nexus.auth.SessionCookies;
import com.nexus.common.config.NexusProperties;
import com.nexus.common.error.ErrorCode;
import com.nexus.common.error.ProblemResponseWriter;
import com.nexus.common.ratelimit.RateLimitFilter;
import com.nexus.common.web.ClientIpResolver;
import com.nexus.common.web.RequestBodySizeFilter;
import com.nexus.common.web.RequestIdFilter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Clock;
import java.util.Arrays;
import java.util.List;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.header.writers.DelegatingRequestMatcherHeaderWriter;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter;
import org.springframework.security.web.header.writers.StaticHeadersWriter;
import org.springframework.security.web.util.matcher.NegatedRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

/** Defines the MVP stateless endpoint boundary; admin services also enforce the ADMIN role. */
@Configuration
@EnableWebSecurity
@EnableMethodSecurity
public class SecurityConfiguration {

    /** The API serves JSON only: nothing may load, run or frame it. */
    static final String API_CONTENT_SECURITY_POLICY = "default-src 'none'; frame-ancestors 'none'";
    /** Swagger UI (local profile only) needs its own scripts and styles. */
    private static final RequestMatcher SWAGGER_UI = request -> request.getRequestURI().startsWith("/swagger-ui");

    private final ProblemResponseWriter problemResponseWriter;
    private final NexusProperties properties;

    public SecurityConfiguration(ProblemResponseWriter problemResponseWriter, NexusProperties properties) {
        this.problemResponseWriter = problemResponseWriter;
        this.properties = properties;
    }

    @Bean
    SecurityFilterChain securityFilterChain(
            HttpSecurity http,
            RequestIdFilter requestIdFilter,
            CsrfHeaderFilter csrfHeaderFilter,
            RequestBodySizeFilter requestBodySizeFilter,
            SessionAuthenticationFilter sessionAuthenticationFilter,
            RateLimitFilter rateLimitFilter) throws Exception {
        http.cors(cors -> {})
                .csrf(csrf -> csrf.disable())
                .httpBasic(httpBasic -> httpBasic.disable())
                .formLogin(formLogin -> formLogin.disable())
                .logout(logout -> logout.disable())
                .requestCache(cache -> cache.disable())
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                // ARCHITECTURE §14.2 (T20.2). Spring Security already sends nosniff, X-Frame-Options
                // DENY, no-store caching, and HSTS on HTTPS requests.
                .headers(headers -> headers
                        .referrerPolicy(referrer -> referrer.policy(
                                ReferrerPolicyHeaderWriter.ReferrerPolicy.STRICT_ORIGIN_WHEN_CROSS_ORIGIN))
                        .addHeaderWriter(new DelegatingRequestMatcherHeaderWriter(
                                new NegatedRequestMatcher(SWAGGER_UI),
                                new StaticHeadersWriter("Content-Security-Policy", API_CONTENT_SECURITY_POLICY))))
                .authorizeHttpRequests(authorize -> authorize
                        .requestMatchers("/actuator/health").permitAll()
                        .requestMatchers("/v3/api-docs/**", "/swagger-ui/**", "/swagger-ui.html").permitAll()
                        .requestMatchers("/ws", "/ws/**").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/auth/me").authenticated()
                        .requestMatchers("/api/auth/**").permitAll()
                        .requestMatchers("/api/buildings/**", "/api/locations/**", "/api/navigation/**").permitAll()
                        .requestMatchers("/api/admin/**").hasRole("ADMIN")
                        .requestMatchers("/error").permitAll()
                        .anyRequest().denyAll())
                .exceptionHandling(exceptionHandling -> exceptionHandling
                        .authenticationEntryPoint(this::writeUnauthenticated)
                        .accessDeniedHandler(this::writeForbidden))
                .addFilterBefore(requestIdFilter, UsernamePasswordAuthenticationFilter.class)
                .addFilterAfter(csrfHeaderFilter, RequestIdFilter.class)
                .addFilterAfter(requestBodySizeFilter, CsrfHeaderFilter.class)
                .addFilterAfter(sessionAuthenticationFilter, RequestBodySizeFilter.class)
                .addFilterAfter(rateLimitFilter, SessionAuthenticationFilter.class);
        return http.build();
    }

    @Bean
    RequestIdFilter requestIdFilter() {
        return new RequestIdFilter();
    }

    @Bean
    CsrfHeaderFilter csrfHeaderFilter() {
        return new CsrfHeaderFilter(problemResponseWriter);
    }

    @Bean
    RequestBodySizeFilter requestBodySizeFilter() {
        return new RequestBodySizeFilter(problemResponseWriter);
    }

    @Bean
    SessionAuthenticationFilter sessionAuthenticationFilter(
            JwtService jwtService, SessionCookies sessionCookies, Environment environment) {
        // API.md §3.1: the Bearer header is accepted only in the local profile.
        boolean local = Arrays.asList(environment.getActiveProfiles()).contains("local");
        return new SessionAuthenticationFilter(jwtService, sessionCookies, local);
    }

    @Bean
    RateLimitFilter rateLimitFilter(Clock clock, ClientIpResolver clientIpResolver) {
        return new RateLimitFilter(clock, clientIpResolver, problemResponseWriter);
    }

    // The filters above run inside the security chain only; keep the servlet container from
    // registering them a second time.
    @Bean
    FilterRegistrationBean<RequestIdFilter> requestIdFilterRegistration(RequestIdFilter filter) {
        return disabled(filter);
    }

    @Bean
    FilterRegistrationBean<CsrfHeaderFilter> csrfHeaderFilterRegistration(CsrfHeaderFilter filter) {
        return disabled(filter);
    }

    @Bean
    FilterRegistrationBean<RequestBodySizeFilter> requestBodySizeFilterRegistration(RequestBodySizeFilter filter) {
        return disabled(filter);
    }

    @Bean
    FilterRegistrationBean<SessionAuthenticationFilter> sessionAuthenticationFilterRegistration(
            SessionAuthenticationFilter filter) {
        return disabled(filter);
    }

    @Bean
    FilterRegistrationBean<RateLimitFilter> rateLimitFilterRegistration(RateLimitFilter filter) {
        return disabled(filter);
    }

    @Bean
    CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration configuration = new CorsConfiguration();
        configuration.setAllowedOrigins(properties.security().allowedOrigins());
        configuration.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        configuration.setAllowedHeaders(List.of("Authorization", "Content-Type", "X-Requested-With", "X-Request-Id"));
        configuration.setExposedHeaders(List.of(RequestIdFilter.HEADER_NAME, "Retry-After", "RateLimit-Limit",
                "RateLimit-Remaining", "RateLimit-Reset"));
        configuration.setAllowCredentials(true);
        configuration.setMaxAge(3600L);

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/api/**", configuration);
        return source;
    }

    private static <T extends jakarta.servlet.Filter> FilterRegistrationBean<T> disabled(T filter) {
        FilterRegistrationBean<T> registration = new FilterRegistrationBean<>(filter);
        registration.setEnabled(false);
        return registration;
    }

    private void writeUnauthenticated(
            HttpServletRequest request,
            HttpServletResponse response,
            org.springframework.security.core.AuthenticationException exception)
            throws IOException {
        problemResponseWriter.write(request, response, ErrorCode.UNAUTHENTICATED, "Authentication is required.");
    }

    private void writeForbidden(
            HttpServletRequest request,
            HttpServletResponse response,
            org.springframework.security.access.AccessDeniedException exception)
            throws IOException {
        problemResponseWriter.write(request, response, ErrorCode.FORBIDDEN, "You are not allowed to perform this action.");
    }
}
