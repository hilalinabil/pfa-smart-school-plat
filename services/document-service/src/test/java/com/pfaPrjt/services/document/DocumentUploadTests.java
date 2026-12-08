package com.pfaPrjt.services.document;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder;

import tools.jackson.databind.JsonNode;

/** README §7.1 steps 1-4: upload, stored file, metadata, access rules on read and download. */
class DocumentUploadTests extends IntegrationTestSupport {

    private static final String URL = "/api/v1/documents";
    private static final Path STORAGE = Path.of("target/test-storage");

    @Test
    void uploadStoresTheFileAndCreatesVersionOne() throws Exception {
        byte[] pdf = TestFiles.pdf();
        JsonNode created = json.readTree(upload(manager, TestFiles.file("Règlement des examens.pdf", pdf),
                        "PUBLIC", null)
                .andExpect(status().isCreated())
                .andExpect(header().exists("Location"))
                .andExpect(jsonPath("$.title").value("Règlement des examens"))
                .andExpect(jsonPath("$.category.code").value("reglements"))
                .andExpect(jsonPath("$.indexingStatus").value("PENDING"))
                .andExpect(jsonPath("$.currentVersion.number").value(1))
                .andExpect(jsonPath("$.currentVersion.contentType").value("application/pdf"))
                .andExpect(jsonPath("$.currentVersion.filename").value("Règlement des examens.pdf"))
                .andExpect(jsonPath("$.currentVersion.sizeBytes").value(pdf.length))
                .andExpect(jsonPath("$.currentVersion.sha256").value(sha256(pdf)))
                .andReturn().getResponse().getContentAsString());

        String key = jdbc.queryForObject("select storage_key from document_version where document_id = ?",
                String.class, UUID.fromString(created.get("id").asString()));
        assertThat(key).matches("\\d{4}/\\d{2}/[0-9a-f-]{36}");
        assertThat(Files.readAllBytes(STORAGE.resolve(key))).isEqualTo(pdf);
    }

    @Test
    void readersDownloadPublicDocumentsWithTheOriginalName() throws Exception {
        String id = uploadedId(manager, TestFiles.file("Calendrier 2026-2027.docx", TestFiles.docx()), "PUBLIC", null);

        mvc.perform(get(URL + "/" + id).header("Authorization", bearer(student)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.currentVersion.contentType")
                        .value("application/vnd.openxmlformats-officedocument.wordprocessingml.document"));
        mvc.perform(get(URL + "/" + id + "/content").header("Authorization", bearer(student)))
                .andExpect(status().isOk())
                .andExpect(content().bytes(TestFiles.docx()))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(header().string("Content-Disposition", "attachment; filename=\"Calendrier 2026-2027.docx\";"
                        + " filename*=UTF-8''Calendrier%202026-2027.docx"));
    }

    @Test
    void restrictedDocumentsAreInvisibleWithoutTheRightPermissionOrDepartment() throws Exception {
        String scolarite = uploadedId(manager, TestFiles.file("procedure.txt", TestFiles.text()), "RESTRICTED", "scolarite");

        // Students and staff of another department get 404, as if it did not exist.
        mvc.perform(get(URL + "/" + scolarite).header("Authorization", bearer(student)))
                .andExpect(status().isNotFound());
        mvc.perform(get(URL + "/" + scolarite + "/content").header("Authorization", bearer(student)))
                .andExpect(status().isNotFound());
        String infoStaff = TestTokens.scopedToken(UUID.randomUUID(), List.of("info"), "document:read:restricted");
        mvc.perform(get(URL + "/" + scolarite).header("Authorization", bearer(infoStaff)))
                .andExpect(status().isNotFound());

        String scolariteStaff = TestTokens.scopedToken(UUID.randomUUID(), List.of("scolarite"), "document:read:restricted");
        mvc.perform(get(URL + "/" + scolarite).header("Authorization", bearer(scolariteStaff)))
                .andExpect(status().isOk());
        mvc.perform(get(URL + "/" + UUID.randomUUID()).header("Authorization", bearer(manager)))
                .andExpect(status().isNotFound());
    }

    @Test
    void uploadNeedsThePermissionAndTheDepartment() throws Exception {
        upload(student, TestFiles.file("a.pdf", TestFiles.pdf()), "PUBLIC", null).andExpect(status().isForbidden());

        String infoUploader = TestTokens.scopedToken(UUID.randomUUID(), List.of("info"), "document:upload");
        upload(infoUploader, TestFiles.file("a.pdf", TestFiles.pdf()), "RESTRICTED", "math")
                .andExpect(status().isForbidden());
        upload(infoUploader, TestFiles.file("a.pdf", TestFiles.pdf()), "PUBLIC", null)
                .andExpect(status().isForbidden());
        upload(infoUploader, TestFiles.file("a.pdf", TestFiles.pdf()), "PUBLIC", "info")
                .andExpect(status().isCreated());
    }

    @Test
    void onlyRealPdfDocxAndTextFilesAreAccepted() throws Exception {
        upload(manager, TestFiles.file("setup.exe", TestFiles.binary()), "PUBLIC", null)
                .andExpect(status().isUnsupportedMediaType());
        upload(manager, TestFiles.file("archive.docx", TestFiles.otherZip()), "PUBLIC", null)
                .andExpect(status().isUnsupportedMediaType());
        upload(manager, TestFiles.file("empty.pdf", new byte[0]), "PUBLIC", null)
                .andExpect(status().isBadRequest());
        // A text file renamed to .pdf: the content decides, and the name must match it.
        upload(manager, TestFiles.file("fake.pdf", TestFiles.text()), "PUBLIC", null)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(
                        "The file name says PDF but the content is TXT. Rename the file or upload the right one."));
        // No extension: the detected one is added.
        upload(manager, TestFiles.file("notes", TestFiles.text()), "PUBLIC", null)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.currentVersion.filename").value("notes.txt"));

        assertThat(jdbc.queryForObject("select count(*) from document", Integer.class)).isEqualTo(1);
    }

    @Test
    void filesOverTheLimitAreRejected() throws Exception {
        byte[] big = new byte[20 * 1024 * 1024 + 1];
        System.arraycopy(TestFiles.pdf(), 0, big, 0, TestFiles.pdf().length);
        upload(manager, TestFiles.file("big.pdf", big), "PUBLIC", null)
                .andExpect(status().isPayloadTooLarge())
                .andExpect(jsonPath("$.message").value("The file is larger than 20 MB."));
    }

    @Test
    void invalidMetadataIsRejectedAndNoFileIsLeftBehind() throws Exception {
        long filesBefore = countFiles();
        mvc.perform(multipart(URL).file(TestFiles.file("a.pdf", TestFiles.pdf()))
                        .param("categoryCode", "reglements").param("visibility", "PUBLIC")
                        .header("Authorization", bearer(manager)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("title"));
        // An unconvertible value is reported first (the form cannot be built, so other checks wait).
        mvc.perform(multipart(URL).file(TestFiles.file("a.pdf", TestFiles.pdf()))
                        .param("title", "T").param("categoryCode", "reglements").param("visibility", "SECRET")
                        .header("Authorization", bearer(manager)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("visibility"));
        upload(manager, TestFiles.file("a.pdf", TestFiles.pdf()), "PUBLIC", null, "unknown-category")
                .andExpect(status().isBadRequest());
        mvc.perform(multipart(URL).param("title", "No file").param("categoryCode", "reglements")
                        .param("visibility", "PUBLIC").header("Authorization", bearer(manager)))
                .andExpect(status().isBadRequest());
        assertThat(countFiles()).isEqualTo(filesBefore);
    }

    // ---------------------------------------------------------------- helpers

    private ResultActions upload(String token, MockMultipartFile file, String visibility, String department)
            throws Exception {
        return upload(token, file, visibility, department, "reglements");
    }

    private ResultActions upload(String token, MockMultipartFile file, String visibility, String department,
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

    private String uploadedId(String token, MockMultipartFile file, String visibility, String department)
            throws Exception {
        String body = upload(token, file, visibility, department).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return json.readTree(body).get("id").asString();
    }

    private static long countFiles() throws Exception {
        if (!Files.exists(STORAGE)) {
            return 0;
        }
        try (var files = Files.walk(STORAGE)) {
            return files.filter(Files::isRegularFile).count();
        }
    }

    private static String sha256(byte[] content) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content));
    }
}
