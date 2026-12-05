package com.nexus.support;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import jakarta.servlet.http.Cookie;
import java.util.concurrent.ThreadLocalRandom;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.MockMvcBuilderCustomizer;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.containers.PostgreSQLContainer;

/**
 * Base for API and service tests against real PostgreSQL 16 with all migrations and the seed
 * (ARCHITECTURE §15). Uses Testcontainers; set {@code NEXUS_TEST_DB_URL} (plus
 * {@code NEXUS_TEST_DB_USERNAME} / {@code NEXUS_TEST_DB_PASSWORD}) to use an existing empty database
 * instead, e.g. where Docker is unavailable.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("local")
@Import(IntegrationTest.TestSupportConfiguration.class)
public abstract class IntegrationTest {

    public static final String ADMIN_EMAIL = "admin@example.test";
    public static final String ADMIN_PASSWORD = "test-admin-password";
    public static final String USER_EMAIL = "user@example.test";
    public static final String USER_PASSWORD = "test-user-password";

    private static final String EXTERNAL_URL = System.getenv("NEXUS_TEST_DB_URL");
    private static final PostgreSQLContainer<?> POSTGRES = EXTERNAL_URL != null ? null : startContainer();

    @Autowired
    protected MockMvc mockMvc;

    @Autowired
    protected JdbcTemplate jdbcTemplate;

    @DynamicPropertySource
    static void nexusProperties(DynamicPropertyRegistry registry) {
        if (POSTGRES != null) {
            registry.add("nexus.database.url", POSTGRES::getJdbcUrl);
            registry.add("nexus.database.username", POSTGRES::getUsername);
            registry.add("nexus.database.password", POSTGRES::getPassword);
        } else {
            registry.add("nexus.database.url", () -> EXTERNAL_URL);
            registry.add("nexus.database.username", () -> System.getenv("NEXUS_TEST_DB_USERNAME"));
            registry.add("nexus.database.password", () -> System.getenv("NEXUS_TEST_DB_PASSWORD"));
        }
        registry.add("nexus.security.jwt-secret", () -> "MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY=");
        registry.add("nexus.security.allowed-origins", () -> "http://localhost:3000");
        registry.add("nexus.seed.sample-data", () -> "true");
        registry.add("nexus.bootstrap.admin-email", () -> ADMIN_EMAIL);
        registry.add("nexus.bootstrap.admin-password", () -> ADMIN_PASSWORD);
        registry.add("nexus.bootstrap.demo-user-email", () -> USER_EMAIL);
        registry.add("nexus.bootstrap.demo-user-password", () -> USER_PASSWORD);
    }

    private static PostgreSQLContainer<?> startContainer() {
        // The runtime role must exist before Flyway runs so the DB2 grants are applied and testable.
        PostgreSQLContainer<?> container = new PostgreSQLContainer<>("postgres:16-alpine")
                .withInitScript("db/create-runtime-role.sql");
        container.start();
        return container;
    }

    protected Cookie adminSession() throws Exception {
        return login(ADMIN_EMAIL, ADMIN_PASSWORD);
    }

    protected Cookie userSession() throws Exception {
        return login(USER_EMAIL, USER_PASSWORD);
    }

    protected Cookie login(String email, String password) throws Exception {
        return mockMvc.perform(write(post("/api/auth/login"),
                        "{\"email\":\"" + email + "\",\"password\":\"" + password + "\"}"))
                .andReturn().getResponse().getCookie("nexus_session");
    }

    /** A state-changing JSON request with the CSRF header the frontend always sends. */
    protected static MockHttpServletRequestBuilder write(MockHttpServletRequestBuilder builder, String json) {
        return builder.header("X-Requested-With", "nexus").contentType(MediaType.APPLICATION_JSON).content(json);
    }

    protected long nodeId(String code) {
        Long id = jdbcTemplate.queryForObject("select id from nexus.navigation_nodes where code = ?", Long.class, code);
        return id == null ? -1 : id;
    }

    protected long edgeId(String sourceCode, String targetCode) {
        Long id = jdbcTemplate.queryForObject("select e.id from nexus.navigation_edges e "
                + "join nexus.navigation_nodes s on s.id = e.source_node_id "
                + "join nexus.navigation_nodes t on t.id = e.target_node_id where s.code = ? and t.code = ?",
                Long.class, sourceCode, targetCode);
        return id == null ? -1 : id;
    }

    protected long seedBuildingId() {
        Long id = jdbcTemplate.queryForObject(
                "select id from nexus.buildings where name = 'NEXUS Demo Block'", Long.class);
        return id == null ? -1 : id;
    }

    @TestConfiguration
    static class TestSupportConfiguration {

        /** Each request gets its own client IP so per-IP rate limits never couple unrelated tests. */
        @Bean
        MockMvcBuilderCustomizer randomClientIp() {
            return builder -> builder.defaultRequest(get("/").with(request -> {
                ThreadLocalRandom random = ThreadLocalRandom.current();
                request.setRemoteAddr("10." + random.nextInt(256) + "." + random.nextInt(256) + "."
                        + random.nextInt(1, 255));
                return request;
            }));
        }
    }
}
