package com.pfaPrjt.services.request;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Full application, real PostgreSQL and Kafka; data wiped before each test (request types kept). */
@SpringBootTest
@AutoConfigureMockMvc
@Import({TestcontainersConfiguration.class, TestTokens.class})
public abstract class IntegrationTestSupport {

    protected static final String URL = "/api/v1/requests";
    /** Permissions of the seeded roles (identity-service V2). */
    protected static final String[] STUDENT = {"request:create", "request:read:own", "request:comment"};
    protected static final String[] AGENT = {"request:read:assigned", "request:process", "request:comment"};
    protected static final String[] MANAGER = {"request:read:department", "request:process", "request:assign",
            "request:comment"};
    protected static final String[] ADMIN = {"request:read:all", "request:process", "request:assign",
            "request:comment", "platform:configure"};
    protected static final byte[] PDF = "%PDF-1.4\n1 0 obj << >> endobj\ntrailer << >>\n%%EOF\n"
            .getBytes(StandardCharsets.ISO_8859_1);

    @Autowired
    protected MockMvc mvc;

    @Autowired
    protected JdbcTemplate jdbc;

    @Autowired
    protected JsonMapper json;

    protected final UUID studentId = UUID.randomUUID();
    protected final UUID otherStudentId = UUID.randomUUID();
    protected final UUID agentId = UUID.randomUUID();
    protected final UUID infoManagerId = UUID.randomUUID();
    protected final UUID mathManagerId = UUID.randomUUID();
    protected final UUID adminId = UUID.randomUUID();
    protected String student;
    protected String otherStudent;
    protected String agent;
    protected String infoManager;
    protected String scolariteManager;
    protected String mathManager;
    protected String admin;

    @BeforeEach
    void cleanDatabase() {
        jdbc.execute("truncate admin_request, request_status_history, request_comment, request_attachment,"
                + " user_directory, outbox_event, processed_event cascade");
        directory(studentId, "Salma", "Étudiante", "STUDENT", "info", "ACTIVE");
        directory(otherStudentId, "Omar", "Étudiant", "STUDENT", "info", "ACTIVE");
        directory(agentId, "Amine", "Agent", "STAFF", "scolarite", "ACTIVE");
        directory(infoManagerId, "Inès", "Responsable", "TEACHER", "info", "ACTIVE");
        directory(mathManagerId, "Mehdi", "Responsable", "TEACHER", "math", "ACTIVE");
        student = TestTokens.token(studentId, STUDENT);
        otherStudent = TestTokens.token(otherStudentId, STUDENT);
        agent = TestTokens.token(agentId, AGENT);
        infoManager = TestTokens.scopedToken(infoManagerId, List.of("info"), MANAGER);
        scolariteManager = TestTokens.scopedToken(UUID.randomUUID(), List.of("scolarite"), MANAGER);
        mathManager = TestTokens.scopedToken(mathManagerId, List.of("math"), MANAGER);
        admin = TestTokens.token(adminId, ADMIN);
    }

    protected void directory(UUID id, String first, String last, String type, String department, String status) {
        jdbc.update("insert into user_directory (user_id, email, first_name, last_name, user_type, department_code,"
                + " account_status, updated_at) values (?, ?, ?, ?, ?, ?, ?, ?)", id, first.toLowerCase() + "@univ.test",
                first, last, type, department, status, Timestamp.from(Instant.now()));
    }

    protected ResultActions submit(String token, String typeCode, MockMultipartFile... files) throws Exception {
        MockMultipartHttpServletRequestBuilder request = multipart(URL);
        for (MockMultipartFile f : files) {
            request.file(f);
        }
        return mvc.perform(request.param("typeCode", typeCode).param("subject", "Ma demande")
                .param("description", "Merci de traiter ma demande.").header("Authorization", bearer(token)));
    }

    protected JsonNode submitted(String token, String typeCode, MockMultipartFile... files) throws Exception {
        return json.readTree(submit(token, typeCode, files).andReturn().getResponse().getContentAsString());
    }

    protected static MockMultipartFile pdf(String name) {
        return new MockMultipartFile("files", name, "application/pdf", PDF);
    }

    protected ResultActions transition(String token, String id, String status, String reason) throws Exception {
        Map<String, Object> body = reason == null ? Map.of("status", status) : Map.of("status", status, "reason", reason);
        return mvc.perform(post(URL + "/" + id + "/transitions").header("Authorization", bearer(token))
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body)));
    }

    protected ResultActions assign(String token, String id, UUID assignee) throws Exception {
        return mvc.perform(put(URL + "/" + id + "/assignee").header("Authorization", bearer(token))
                .contentType(MediaType.APPLICATION_JSON)
                .content(assignee == null ? "{\"assigneeId\":null}" : "{\"assigneeId\":\"" + assignee + "\"}"));
    }

    protected ResultActions comment(String token, String id, String body, boolean internal) throws Exception {
        return mvc.perform(post(URL + "/" + id + "/comments").header("Authorization", bearer(token))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("body", body, "internal", internal))));
    }

    protected List<String> outboxTypes() {
        return jdbc.queryForList("select event_type from outbox_event order by created_at", String.class);
    }

    protected static String bearer(String token) {
        return "Bearer " + token;
    }
}
