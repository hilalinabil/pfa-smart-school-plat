package com.pfaPrjt.services.document.config;

import org.apache.kafka.common.TopicPartition;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.util.backoff.ExponentialBackOff;

import com.pfaPrjt.services.document.event.Topics;

import tools.jackson.core.JacksonException;

/**
 * Consumer error handling: a failing message is retried with exponential back-off, then
 * published to the dead-letter topic so it does not block the partition. Messages that can
 * never succeed (malformed JSON) go to the dead-letter topic at once.
 */
@Configuration
public class KafkaConfig {

    private static final Logger log = LoggerFactory.getLogger(KafkaConfig.class);

    @Bean
    DefaultErrorHandler kafkaErrorHandler(KafkaTemplate<String, String> template) {
        DeadLetterPublishingRecoverer recoverer = new DeadLetterPublishingRecoverer(template, (record, ex) -> {
            log.error("Giving up on message {}-{}@{} (key {}); sending it to {}", record.topic(), record.partition(),
                    record.offset(), record.key(), Topics.PROCESSING_RESULTS_DLT, ex);
            return new TopicPartition(Topics.PROCESSING_RESULTS_DLT, -1);
        });
        ExponentialBackOff backOff = new ExponentialBackOff(1_000L, 2.0);
        backOff.setMaxAttempts(4);
        DefaultErrorHandler handler = new DefaultErrorHandler(recoverer, backOff);
        handler.addNotRetryableExceptions(JacksonException.class, IllegalArgumentException.class);
        return handler;
    }
}
