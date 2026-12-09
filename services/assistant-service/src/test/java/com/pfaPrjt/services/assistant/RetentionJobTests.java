package com.pfaPrjt.services.assistant;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import com.pfaPrjt.services.assistant.service.RetentionJob;

/** Retention policy: inactive conversations disappear with their messages and citations. */
class RetentionJobTests extends IntegrationTestSupport {

    @Autowired
    private RetentionJob retention;

    @Test
    void deletesOnlyInactiveConversationsWithTheirMessages() throws Exception {
        UUID old = conversationId(alice);
        UUID recent = conversationId(alice);
        AI.reply(200, answered("Réponse [1].", UUID.randomUUID()));
        ask(alice, old, "Question ancienne ?").andReturn();
        ask(alice, recent, "Question récente ?").andReturn();
        // Default retention: 180 days.
        jdbc.update("update conversation set updated_at = now() - interval '181 days' where id = ?", old);

        assertThat(retention.deleteInactive()).isEqualTo(1);

        assertThat(jdbc.queryForList("select id from conversation", UUID.class)).containsExactly(recent);
        assertThat(jdbc.queryForObject("select count(*) from chat_message where conversation_id = ?", Integer.class,
                old)).isZero();
        assertThat(jdbc.queryForObject("select count(*) from message_citation", Integer.class)).isEqualTo(1);
    }
}
