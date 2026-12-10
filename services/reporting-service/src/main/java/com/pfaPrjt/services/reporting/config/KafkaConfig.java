package com.pfaPrjt.services.reporting.config;

import org.apache.kafka.common.TopicPartition;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.util.backoff.ExponentialBackOff;

import com.pfaPrjt.services.reporting.event.Topics;

import tools.jackson.core.JacksonException;

/**
 * Consumer error handling (same rule as every consumer of the platform): a failing message is
 * retried with exponential back-off, then published to {@code <topic>.reporting-service.dlt}
 * so it does not block its partition. Messages that can never succeed (malformed JSON, missing
 * field) go to the dead-letter topic at once. Platform default: 5 attempts, 1 s then doubling.
 */
@Configuration
public class KafkaConfig {

    private static final Logger log = LoggerFactory.getLogger(KafkaConfig.class);

    @Bean
    DefaultErrorHandler kafkaErrorHandler(KafkaTemplate<String, String> template) {
        DeadLetterPublishingRecoverer recoverer = new DeadLetterPublishingRecoverer(template, (record, ex) -> {
            String dlt = Topics.deadLetter(record.topic());
            log.error("Giving up on message {}-{}@{} (key {}); sending it to {}: {}", record.topic(),
                    record.partition(), record.offset(), record.key(), dlt, rootMessage(ex));
            return new TopicPartition(dlt, -1);
        });
        ExponentialBackOff backOff = new ExponentialBackOff(1_000L, 2.0);
        backOff.setMaxAttempts(4);
        DefaultErrorHandler handler = new DefaultErrorHandler(recoverer, backOff);
        handler.addNotRetryableExceptions(JacksonException.class, IllegalArgumentException.class);
        return handler;
    }

    private static String rootMessage(Throwable ex) {
        Throwable t = ex;
        while (t.getCause() != null) {
            t = t.getCause();
        }
        return t.getClass().getSimpleName() + ": " + t.getMessage();
    }
}
