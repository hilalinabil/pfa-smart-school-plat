package com.pfaPrjt.services.document;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder;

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

    protected static final String URL = "/api/v1/documents";

    /** Multipart upload in category "reglements"; the title is the file name without extension. */
    protected ResultActions upload(String token, MockMultipartFile file, String visibility, String department)
            throws Exception {
        return upload(token, file, visibility, department, "reglements");
    }

    protected ResultActions upload(String token, MockMultipartFile file, String visibility, String department,
            String category) throws Exception {
        MockMultipartHttpServletRequestBuilder request = multipart(URL).file(file);
        request.param("title", file.getOriginalFilename().replaceAll("\\.[a-z]+$", ""))
                .param("description", "Test document")
                .param("categoryCode", category)
                .param("visibility", visibility)
                .header("Authorization", bearer(token));
        if (department != null) {
            request.param("departmentCode", department);
        }
        return mvc.perform(request);
    }

    protected String uploadedId(String token, MockMultipartFile file, String visibility, String department)
            throws Exception {
        String body = upload(token, file, visibility, department).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return json.readTree(body).get("id").asString();
    }

    protected String toJson(Object value) {
        return json.writeValueAsString(value);
    }

    protected static String bearer(String token) {
        return "Bearer " + token;
    }
}
