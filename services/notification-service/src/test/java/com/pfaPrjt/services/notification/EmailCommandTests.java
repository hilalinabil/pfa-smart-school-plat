package com.pfaPrjt.services.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.time.Duration;
import java.util.List;
import java.util.UUID;

import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.kafka.core.ConsumerFactory;

import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;
import jakarta.mail.internet.MimeMultipart;
import tools.jackson.databind.node.ObjectNode;

/** notification.commands -> email (contracts/events/notification.commands.md). */
class EmailCommandTests extends IntegrationTestSupport {

    private static final String LINK = "http://localhost/activate?token=secret-one-time-token";

    @Autowired
    private ConsumerFactory<String, String> consumerFactory;

    private ObjectNode activation(UUID userId, String email) {
        ObjectNode p = payload();
        p.put("recipientUserId", userId.toString());
        p.put("recipientEmail", email);
        p.put("channel", "EMAIL");
        p.put("template", "account-activation");
        ObjectNode params = p.putObject("parameters");
        params.put("activationLink", LINK);
        params.put("expiresAt", "2026-12-12T17:30:00Z");
        return p;
    }

    @Test
    void activationEmailIsSentWithTheLinkAndRecordedWithoutIt() throws Exception {
        UUID eventId = publish("notification.commands", aliceId.toString(), "NotificationRequested",
                activation(aliceId, "alice@univ.test"));

        await().atMost(Duration.ofSeconds(20)).until(() -> mail.sent().size() == 1);
        MimeMessage message = mail.sent().get(0);
        assertThat(((InternetAddress) message.getAllRecipients()[0]).getAddress()).isEqualTo("alice@univ.test");
        assertThat(message.getSubject()).contains("Activez votre compte");
        String content = allText(message);
        assertThat(content).contains(LINK).contains("12 décembre 2026 à 18h30");   // test zone is a fixed +01:00

        await().atMost(Duration.ofSeconds(10)).until(() -> count("email_delivery") == 1);
        assertThat(jdbc.queryForObject("select template from email_delivery where source_event_id = ?",
                String.class, eventId)).isEqualTo("account-activation");
        // The one-time secret is stored nowhere in the database.
        String dump = String.join("|", jdbc.queryForList(
                "select concat_ws(',', recipient_email, template, status) from email_delivery", String.class));
        assertThat(dump).doesNotContain("secret-one-time-token");
    }

    @Test
    void aRedeliveredCommandSendsOneEmail() throws Exception {
        UUID eventId = UUID.randomUUID();
        publish("notification.commands", aliceId.toString(), eventId, "NotificationRequested",
                activation(aliceId, "alice@univ.test"));
        publish("notification.commands", aliceId.toString(), eventId, "NotificationRequested",
                activation(aliceId, "alice@univ.test"));
        UUID marker = publish("notification.commands", bobId.toString(), "NotificationRequested",
                activation(bobId, "bob@univ.test"));

        await().atMost(Duration.ofSeconds(20)).until(() -> processed(marker));
        assertThat(mail.sent()).hasSize(2);
    }

    @Test
    void smtpOutageIsRetriedUntilTheEmailGoesOut() throws Exception {
        mail.failNext(2);
        publish("notification.commands", aliceId.toString(), "NotificationRequested",
                activation(aliceId, "alice@univ.test"));

        await().atMost(Duration.ofSeconds(20)).until(() -> mail.sent().size() == 1);
        assertThat(mail.attempts()).isEqualTo(3);
        await().atMost(Duration.ofSeconds(10)).until(() -> count("email_delivery") == 1);
    }

    @Test
    void unknownTemplateGoesToTheDeadLetterTopicWithoutRetry() throws Exception {
        ObjectNode p = activation(aliceId, "alice@univ.test");
        p.put("template", "does-not-exist");
        UUID eventId = publish("notification.commands", aliceId.toString(), "NotificationRequested", p);

        try (Consumer<String, String> dlt = consumerFactory.createConsumer("test-" + UUID.randomUUID(), null)) {
            dlt.subscribe(List.of("notification.commands.notification-service.dlt"));
            await().atMost(Duration.ofSeconds(20)).until(() -> {
                for (ConsumerRecord<String, String> r : dlt.poll(Duration.ofMillis(500))) {
                    if (r.value().contains(eventId.toString())) {
                        return true;
                    }
                }
                return false;
            });
        }
        assertThat(mail.attempts()).isZero();
        assertThat(processed(eventId)).isFalse();
    }

    private boolean processed(UUID eventId) {
        return jdbc.queryForObject("select count(*) from processed_event where event_id = ?", Integer.class,
                eventId) == 1;
    }

    private int count(String table) {
        return jdbc.queryForObject("select count(*) from " + table, Integer.class);
    }

    private static String allText(MimeMessage message) throws Exception {
        StringBuilder out = new StringBuilder();
        collect(message.getContent(), out);
        return out.toString();
    }

    private static void collect(Object content, StringBuilder out) throws Exception {
        if (content instanceof MimeMultipart multipart) {
            for (int i = 0; i < multipart.getCount(); i++) {
                collect(multipart.getBodyPart(i).getContent(), out);
            }
        } else {
            out.append(content).append('\n');
        }
    }
}
