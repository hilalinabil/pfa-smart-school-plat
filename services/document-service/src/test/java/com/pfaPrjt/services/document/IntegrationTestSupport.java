package com.pfaPrjt.services.document;

import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

import tools.jackson.databind.json.JsonMapper;

/** Full application with real PostgreSQL and Kafka; documents and added categories are wiped before each test. */
@SpringBootTest
@AutoConfigureMockMvc
@Import({TestcontainersConfiguration.class, TestTokens.class})
public abstract class IntegrationTestSupport {

    /** Document permissions of the seeded roles (identity-service V2). */
    protected static final String[] STUDENT_PERMISSIONS = {"document:read:public", "assistant:use"};
    protected static final String[] MANAGER_PERMISSIONS = {"document:read:public", "document:read:restricted",
            "document:upload", "document:update", "document:delete", "document:manage-access"};

    protected static final int SEEDED_CATEGORIES = 6;

    @Autowired
    protected MockMvc mvc;

    @Autowired
    protected JdbcTemplate jdbc;

    @Autowired
    protected JsonMapper json;

    protected final UUID managerId = UUID.randomUUID();
    protected final UUID studentId = UUID.randomUUID();
    protected String manager;
    protected String student;

    @BeforeEach
    void cleanDatabase() {
        jdbc.execute("truncate document_version, document, outbox_event, processed_event");
        jdbc.update("delete from category where created_by is not null");
        manager = TestTokens.token(managerId, MANAGER_PERMISSIONS);
        student = TestTokens.token(studentId, STUDENT_PERMISSIONS);
    }

    protected String toJson(Object value) {
        return json.writeValueAsString(value);
    }

    protected static String bearer(String token) {
        return "Bearer " + token;
    }
}
