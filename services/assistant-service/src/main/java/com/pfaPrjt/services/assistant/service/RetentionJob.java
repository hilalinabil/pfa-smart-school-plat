package com.pfaPrjt.services.assistant.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import com.pfaPrjt.services.assistant.config.AssistantProperties;
import com.pfaPrjt.services.assistant.repository.ConversationRepository;

/**
 * Retention policy (README §5): conversations without activity for {@code assistant.retention.days}
 * are deleted with their messages and citations. Small batches keep transactions short.
 */
@Component
public class RetentionJob {

    private static final Logger log = LoggerFactory.getLogger(RetentionJob.class);
    private static final int BATCH_SIZE = 500;

    private final ConversationRepository conversations;
    private final TransactionTemplate transactions;
    private final AssistantProperties properties;
    private final Clock clock;

    public RetentionJob(ConversationRepository conversations, TransactionTemplate transactions,
            AssistantProperties properties, Clock clock) {
        this.conversations = conversations;
        this.transactions = transactions;
        this.properties = properties;
        this.clock = clock;
    }

    @Scheduled(cron = "${assistant.retention.cron:0 15 3 * * *}")
    public void run() {
        deleteInactive();
    }

    /** @return number of conversations deleted */
    public int deleteInactive() {
        Instant before = clock.instant().minus(Duration.ofDays(properties.retention().days()));
        int total = 0;
        Integer deleted;
        do {
            deleted = transactions.execute(status -> {
                List<UUID> ids = conversations.findIdsInactiveSince(before, PageRequest.of(0, BATCH_SIZE));
                conversations.deleteAllByIdInBatch(ids);
                return ids.size();
            });
            total += deleted == null ? 0 : deleted;
        } while (deleted != null && deleted == BATCH_SIZE);
        log.info("Retention: deleted {} conversations inactive since {}", total, before);
        return total;
    }
}
