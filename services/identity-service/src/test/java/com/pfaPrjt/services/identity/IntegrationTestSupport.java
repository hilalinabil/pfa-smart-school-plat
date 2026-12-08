package com.pfaPrjt.services.identity;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Base class of the integration tests: full application, real PostgreSQL and Kafka, real
 * tokens obtained through the login endpoint. Account data is wiped before each test.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
public abstract class IntegrationTestSupport {

    public static final UUID ROLE_STUDENT = UUID.fromString("a0000000-0000-4000-8000-000000000001");
    public static final UUID ROLE_AGENT = UUID.fromString("a0000000-0000-4000-8000-000000000002");
    public static final UUID ROLE_ADMIN = UUID.fromString("a0000000-0000-4000-8000-000000000004");
    public static final String PASSWORD = "correct-horse-battery";

    @Autowired
    protected MockMvc mvc;

    @Autowired
    protected JdbcTemplate jdbc;

    @Autowired
    protected JsonMapper json;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @BeforeEach
    void cleanDatabase() {
        jdbc.execute("truncate account, credential, role_assignment, refresh_token, activation_token,"
                + " outbox_event, processed_event cascade");
        jdbc.update("delete from role where id not in (?, ?, ?, ?)", ROLE_STUDENT, ROLE_AGENT,
                UUID.fromString("a0000000-0000-4000-8000-000000000003"), ROLE_ADMIN);
    }

    /** An ACTIVE account with a password and the given global roles. */
    protected UUID activeAccount(String email, UUID... roleIds) {
        UUID id = UUID.randomUUID();
        Instant now = Instant.now();
        jdbc.update("insert into account (id, email, status, created_at, activated_at) values (?, ?, 'ACTIVE', ?, ?)",
                id, email, java.sql.Timestamp.from(now), java.sql.Timestamp.from(now));
        jdbc.update("insert into credential (account_id, password_hash, updated_at) values (?, ?, ?)",
                id, passwordEncoder.encode(PASSWORD), java.sql.Timestamp.from(now));
        for (UUID roleId : roleIds) {
            jdbc.update("insert into role_assignment (id, account_id, role_id, assigned_at) values (?, ?, ?, ?)",
                    UUID.randomUUID(), id, roleId, java.sql.Timestamp.from(now));
        }
        return id;
    }

    protected JsonNode login(String email, String password) throws Exception {
        String body = mvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(java.util.Map.of("email", email, "password", password))))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return json.readTree(body);
    }

    protected String accessToken(String email) throws Exception {
        return login(email, PASSWORD).get("accessToken").asString();
    }

    protected static String bearer(String token) {
        return "Bearer " + token;
    }

    protected String toJson(Object value) {
        return json.writeValueAsString(value);
    }

    /** Event types written to the outbox, oldest first. */
    protected java.util.List<String> outboxEventTypes() {
        return jdbc.queryForList("select event_type from outbox_event order by created_at", String.class);
    }
}
