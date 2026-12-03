package com.pfaPrjt.services.user;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Full application with real PostgreSQL and Kafka; profile data is wiped before each test. */
@SpringBootTest
@AutoConfigureMockMvc
@Import({TestcontainersConfiguration.class, TestTokens.class})
public abstract class IntegrationTestSupport {

    public static final UUID ROLE_STUDENT = UUID.fromString("a0000000-0000-4000-8000-000000000001");

    /** Permissions of the seeded Administrateur role that matter here. */
    protected static final String[] ADMIN_PERMISSIONS = {
            "user:create", "user:read:all", "user:update:all", "user:read:own", "user:update:own"};
    protected static final String[] STUDENT_PERMISSIONS = {"user:read:own", "user:update:own"};

    @Autowired
    protected MockMvc mvc;

    @Autowired
    protected JdbcTemplate jdbc;

    @Autowired
    protected JsonMapper json;

    protected final UUID adminId = UUID.randomUUID();
    protected String admin;

    @BeforeEach
    void cleanDatabase() {
        jdbc.execute("truncate user_profile, outbox_event, processed_event");
        admin = TestTokens.token(adminId, ADMIN_PERMISSIONS);
    }

    protected String toJson(Object value) {
        return json.writeValueAsString(value);
    }

    protected static String bearer(String token) {
        return "Bearer " + token;
    }

    /** Registers a student of programme ing-info through the API and returns the response. */
    protected JsonNode registerStudent(String email) throws Exception {
        String body = mvc.perform(post("/api/v1/users").header("Authorization", bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(toJson(Map.of(
                                "email", email,
                                "firstName", "Amina",
                                "lastName", "El Idrissi",
                                "userType", "STUDENT",
                                "programmeCode", "ing-info",
                                "initialRoles", java.util.List.of(Map.of("roleId", ROLE_STUDENT.toString()))))))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return json.readTree(body);
    }

    protected java.util.List<String> outboxEventTypes() {
        return jdbc.queryForList("select event_type from outbox_event order by created_at", String.class);
    }
}
