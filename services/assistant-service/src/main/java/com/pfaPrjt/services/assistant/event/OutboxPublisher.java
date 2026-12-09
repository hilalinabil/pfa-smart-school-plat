package com.pfaPrjt.services.assistant.event;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.TimeUnit;

import org.apache.kafka.clients.producer.ProducerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import com.pfaPrjt.services.assistant.entity.OutboxEvent;
import com.pfaPrjt.services.assistant.repository.OutboxEventRepository;

/**
 * Sends outbox rows to Kafka (at-least-once). Consumers are idempotent on {@code eventId},
 * so a row that is sent but not yet marked as published (crash in between) is harmless.
 *
 * <p>A batch stops at the first failure, so the remaining events keep their order and are
 * retried on the next run.
 */
@Component
public class OutboxPublisher {

    private static final Logger log = LoggerFactory.getLogger(OutboxPublisher.class);
    private static final int BATCH_SIZE = 100;
    private static final long SEND_TIMEOUT_SECONDS = 10;
    private static final Duration RETENTION = Duration.ofDays(7);

    private final OutboxEventRepository repository;
    private final KafkaTemplate<String, String> kafkaTemplate;
    private final TransactionTemplate transactionTemplate;
    private final Clock clock;

    public OutboxPublisher(OutboxEventRepository repository, KafkaTemplate<String, String> kafkaTemplate,
            TransactionTemplate transactionTemplate, Clock clock) {
        this.repository = repository;
        this.kafkaTemplate = kafkaTemplate;
        this.transactionTemplate = transactionTemplate;
        this.clock = clock;
    }

    @Scheduled(fixedDelayString = "${assistant.outbox.poll-interval:500ms}")
    public void publishPending() {
        Integer sent;
        do {
            sent = transactionTemplate.execute(status -> publishBatch());
        } while (sent != null && sent == BATCH_SIZE);
    }

    /** Deletes published events after a week; they are only kept for troubleshooting. */
    @Scheduled(cron = "${assistant.outbox.cleanup-cron:0 30 3 * * *}")
    public void deleteOldPublished() {
        Integer deleted = transactionTemplate.execute(
                status -> repository.deletePublishedBefore(clock.instant().minus(RETENTION)));
        log.info("Deleted {} published outbox events", deleted);
    }

    private int publishBatch() {
        List<OutboxEvent> batch = repository.lockNextBatch(BATCH_SIZE);
        int sent = 0;
        for (OutboxEvent event : batch) {
            try {
                ProducerRecord<String, String> record =
                        new ProducerRecord<>(event.getTopic(), event.getMessageKey(), event.getPayload());
                record.headers().add("eventType", event.getEventType().getBytes(StandardCharsets.UTF_8));
                kafkaTemplate.send(record).get(SEND_TIMEOUT_SECONDS, TimeUnit.SECONDS);
                event.markPublished(clock.instant());
                sent++;
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                event.markFailedAttempt();
                break;
            } catch (Exception e) {
                event.markFailedAttempt();
                log.warn("Could not publish outbox event {} ({}) to {}; will retry: {}",
                        event.getId(), event.getEventType(), event.getTopic(), e.getMessage());
                break;
            }
        }
        return sent;
    }
}
