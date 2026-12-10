package com.pfaPrjt.services.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import com.pfaPrjt.services.notification.service.MailTemplates;
import com.pfaPrjt.services.notification.service.RetentionJob;

class RetentionAndTemplateTests extends IntegrationTestSupport {

    @Autowired
    private RetentionJob retention;

    @Autowired
    private MailTemplates templates;

    private void insert(Instant createdAt) {
        jdbc.update("insert into notification (id, recipient_id, category, title, body, source_event_id, created_at)"
                + " values (?, ?, 'ACCOUNT', 't', 'b', ?, ?)", UUID.randomUUID(), aliceId, UUID.randomUUID(),
                Timestamp.from(createdAt));
    }

    @Test
    void retentionDeletesOnlyOldNotifications() {
        insert(Instant.now().minus(200, ChronoUnit.DAYS));
        insert(Instant.now().minus(10, ChronoUnit.DAYS));
        assertThat(retention.run()).isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from notification", Integer.class)).isEqualTo(1);
    }

    @Test
    void templateValuesAreEscapedInHtmlAndRequired() {
        MailTemplates.RenderedMail mail = templates.render("account-activation",
                Map.of("activationLink", "http://x/a?token=1&<b>", "expiresAt", "not-a-date"));
        assertThat(mail.html()).contains("token=1&amp;&lt;b&gt;").doesNotContain("<b>");
        assertThat(mail.text()).contains("token=1&<b>").contains("not-a-date");

        assertThatThrownBy(() -> templates.render("account-activation", Map.of("activationLink", "x")))
                .hasMessageContaining("expiresAt");
        assertThatThrownBy(() -> templates.render("../application", Map.of()))
                .isInstanceOf(MailTemplates.TemplateException.class);
    }
}
