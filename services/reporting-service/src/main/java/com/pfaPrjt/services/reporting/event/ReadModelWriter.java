package com.pfaPrjt.services.reporting.event;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.Set;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * Applies one event to the read models. Rows are upserted, because events of different topics
 * (user.events and identity.events, document.events and document.processing.results) can be
 * read in any order, notably when the models are rebuilt from the start of the topics.
 * Events of one topic and key arrive in order (same partition).
 */
@Component
class ReadModelWriter {

    private static final Set<String> DECISIONS = Set.of("APPROVED", "REJECTED");
    private static final Set<String> FINAL = Set.of("REJECTED", "CLOSED", "CANCELLED");

    private final JdbcClient jdbc;

    ReadModelWriter(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    void apply(String topic, EventEnvelope event) {
        Payload p = new Payload(event.payload());
        Instant at = event.occurredAt();
        switch (topic) {
            case Topics.REQUEST_EVENTS -> request(event.eventType(), p, at);
            case Topics.USER_EVENTS -> user(event.eventType(), p, at);
            case Topics.IDENTITY_EVENTS -> account(event.eventType(), p, at);
            case Topics.DOCUMENT_EVENTS -> document(event.eventType(), p, at);
            case Topics.DOCUMENT_RESULTS -> indexingResult(event.eventType(), p, at);
            case Topics.ASSISTANT_EVENTS -> answer(event.eventType(), p, at);
            default -> { }
        }
    }

    // ---- request.events ------------------------------------------------------------------

    private void request(String type, Payload p, Instant at) {
        String status;
        UUID assignee;
        Instant submittedAt = null;
        Instant changedAt = at;
        switch (type) {
            case "RequestSubmitted" -> {
                status = "SUBMITTED";
                assignee = null;
                submittedAt = p.instant("submittedAt", at);
            }
            case "RequestAssigned" -> {
                status = p.requiredText("status");
                assignee = p.uuid("assigneeId");
            }
            case "RequestStatusChanged" -> {
                status = p.requiredText("toStatus");
                assignee = p.uuid("assigneeId");
                changedAt = p.instant("changedAt", at);
            }
            default -> {
                return;   // comments and attachments do not change the statistics
            }
        }
        jdbc.sql("""
                INSERT INTO request_fact (request_id, reference, type_code, type_label, department_code, status,
                                          assignee_id, submitted_at, decided_at, finished_at, updated_at)
                VALUES (:id, :reference, :typeCode, :typeLabel, :department, :status,
                        :assignee, :submittedAt, :decidedAt, :finishedAt, :at)
                ON CONFLICT (request_id) DO UPDATE SET
                    reference = EXCLUDED.reference, type_code = EXCLUDED.type_code, type_label = EXCLUDED.type_label,
                    department_code = EXCLUDED.department_code, status = EXCLUDED.status,
                    assignee_id = EXCLUDED.assignee_id,
                    submitted_at = COALESCE(request_fact.submitted_at, EXCLUDED.submitted_at),
                    decided_at = COALESCE(request_fact.decided_at, EXCLUDED.decided_at),
                    finished_at = COALESCE(EXCLUDED.finished_at, request_fact.finished_at),
                    updated_at = EXCLUDED.updated_at
                WHERE request_fact.updated_at <= EXCLUDED.updated_at
                """)
                .param("id", p.requiredUuid("requestId"))
                .param("reference", p.text("reference"))
                .param("typeCode", p.text("typeCode"))
                .param("typeLabel", p.text("typeLabel"))
                .param("department", p.text("departmentCode"))
                .param("status", status)
                .param("assignee", assignee)
                .param("submittedAt", ts(submittedAt))
                .param("decidedAt", DECISIONS.contains(status) ? ts(changedAt) : null)
                .param("finishedAt", FINAL.contains(status) ? ts(changedAt) : null)
                .param("at", ts(at))
                .update();
    }

    // ---- user.events, identity.events ------------------------------------------------------

    private void user(String type, Payload p, Instant at) {
        if (!type.equals("UserRegistered") && !type.equals("UserProfileUpdated")) {
            return;
        }
        jdbc.sql("""
                INSERT INTO user_fact (user_id, user_type, department_code, account_status, registered_at, updated_at)
                VALUES (:id, :userType, :department, 'PENDING_ACTIVATION', :registeredAt, :at)
                ON CONFLICT (user_id) DO UPDATE SET
                    user_type = EXCLUDED.user_type, department_code = EXCLUDED.department_code,
                    registered_at = COALESCE(user_fact.registered_at, EXCLUDED.registered_at),
                    updated_at = EXCLUDED.updated_at
                """)
                .param("id", p.requiredUuid("userId"))
                .param("userType", p.text("userType"))
                .param("department", p.text("departmentCode"))
                .param("registeredAt", type.equals("UserRegistered") ? ts(at) : null)
                .param("at", ts(at))
                .update();
    }

    private void account(String type, Payload p, Instant at) {
        String status = switch (type) {
            case "AccountCreated" -> "PENDING_ACTIVATION";
            case "AccountActivated" -> "ACTIVE";
            case "AccountDeactivated" -> "DEACTIVATED";
            case "AccountReactivated" -> p.requiredText("status");
            default -> null;   // role and password events do not change the statistics
        };
        if (status == null) {
            return;
        }
        jdbc.sql("""
                INSERT INTO user_fact (user_id, account_status, updated_at) VALUES (:id, :status, :at)
                ON CONFLICT (user_id) DO UPDATE SET account_status = EXCLUDED.account_status, updated_at = EXCLUDED.updated_at
                """)
                .param("id", p.requiredUuid("userId"))
                .param("status", status)
                .param("at", ts(at))
                .update();
    }

    // ---- document.events, document.processing.results --------------------------------------

    private void document(String type, Payload p, Instant at) {
        UUID id = p.requiredUuid("documentId");
        switch (type) {
            case "DocumentUploaded", "DocumentProcessingRequested" -> {
                Integer version = p.integer("versionNumber");
                jdbc.sql("""
                        INSERT INTO document_fact (document_id, category_code, visibility, department_code,
                                                   current_version, indexing_status, indexing_status_at, uploaded_at, updated_at)
                        VALUES (:id, :category, :visibility, :department, :version, 'PENDING', :at, :uploadedAt, :at)
                        ON CONFLICT (document_id) DO UPDATE SET
                            category_code = EXCLUDED.category_code, visibility = EXCLUDED.visibility,
                            department_code = EXCLUDED.department_code,
                            uploaded_at = COALESCE(document_fact.uploaded_at, EXCLUDED.uploaded_at),
                            indexing_status = CASE WHEN EXCLUDED.current_version >= document_fact.current_version
                                    AND (document_fact.indexing_status_at IS NULL OR document_fact.indexing_status_at <= EXCLUDED.indexing_status_at)
                                THEN 'PENDING' ELSE document_fact.indexing_status END,
                            indexing_status_at = GREATEST(document_fact.indexing_status_at, EXCLUDED.indexing_status_at),
                            current_version = GREATEST(document_fact.current_version, EXCLUDED.current_version),
                            updated_at = EXCLUDED.updated_at
                        """)
                        .param("id", id)
                        .param("category", p.text("categoryCode"))
                        .param("visibility", p.text("visibility"))
                        .param("department", p.text("departmentCode"))
                        .param("version", version == null ? 1 : version)
                        .param("uploadedAt", type.equals("DocumentUploaded") ? ts(at) : null)
                        .param("at", ts(at))
                        .update();
            }
            case "DocumentMetadataUpdated" -> jdbc.sql("""
                        INSERT INTO document_fact (document_id, category_code, updated_at) VALUES (:id, :category, :at)
                        ON CONFLICT (document_id) DO UPDATE SET category_code = EXCLUDED.category_code, updated_at = EXCLUDED.updated_at
                        """)
                    .param("id", id).param("category", p.text("categoryCode")).param("at", ts(at)).update();
            case "DocumentAccessChanged" -> jdbc.sql("""
                        INSERT INTO document_fact (document_id, visibility, department_code, updated_at)
                        VALUES (:id, :visibility, :department, :at)
                        ON CONFLICT (document_id) DO UPDATE SET visibility = EXCLUDED.visibility,
                            department_code = EXCLUDED.department_code, updated_at = EXCLUDED.updated_at
                        """)
                    .param("id", id).param("visibility", p.text("visibility"))
                    .param("department", p.text("departmentCode")).param("at", ts(at)).update();
            case "DocumentDeleted" -> jdbc.sql("""
                        INSERT INTO document_fact (document_id, deleted, updated_at) VALUES (:id, TRUE, :at)
                        ON CONFLICT (document_id) DO UPDATE SET deleted = TRUE, updated_at = EXCLUDED.updated_at
                        """)
                    .param("id", id).param("at", ts(at)).update();
            default -> { }
        }
    }

    private void indexingResult(String type, Payload p, Instant at) {
        String status = switch (type) {
            case "DocumentIndexed" -> "INDEXED";
            case "DocumentProcessingFailed" -> "FAILED";
            default -> null;
        };
        if (status == null) {
            return;
        }
        Integer version = p.integer("versionNumber");
        // A result for an older version, or older than the last status, never wins.
        jdbc.sql("""
                INSERT INTO document_fact (document_id, current_version, indexing_status, indexing_status_at, updated_at)
                VALUES (:id, :version, :status, :at, :at)
                ON CONFLICT (document_id) DO UPDATE SET
                    indexing_status = EXCLUDED.indexing_status, indexing_status_at = EXCLUDED.indexing_status_at,
                    current_version = EXCLUDED.current_version, updated_at = EXCLUDED.updated_at
                WHERE document_fact.current_version <= EXCLUDED.current_version
                  AND (document_fact.indexing_status_at IS NULL OR document_fact.indexing_status_at <= EXCLUDED.indexing_status_at)
                """)
                .param("id", p.requiredUuid("documentId"))
                .param("version", version == null ? 1 : version)
                .param("status", status)
                .param("at", ts(at))
                .update();
    }

    // ---- assistant.events ------------------------------------------------------------------

    private void answer(String type, Payload p, Instant at) {
        if (!type.equals("AssistantQuestionAnswered")) {
            return;
        }
        jdbc.sql("""
                INSERT INTO assistant_answer (answer_id, user_id, answer_status, latency_ms, citation_count, answered_at)
                VALUES (:id, :userId, :status, :latency, :citations, :answeredAt)
                ON CONFLICT (answer_id) DO NOTHING
                """)
                .param("id", p.requiredUuid("answerMessageId"))
                .param("userId", p.uuid("userId"))
                .param("status", p.requiredText("answerStatus"))
                .param("latency", p.integer("latencyMs"))
                .param("citations", p.integer("citationCount"))
                .param("answeredAt", ts(p.instant("answeredAt", at)))
                .update();
    }

    private static Timestamp ts(Instant instant) {
        return instant == null ? null : Timestamp.from(instant);
    }
}
