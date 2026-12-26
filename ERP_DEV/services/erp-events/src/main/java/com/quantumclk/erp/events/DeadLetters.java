package com.quantumclk.erp.events;

import java.time.Duration;
import java.util.List;

import org.apache.kafka.common.TopicPartition;
import org.springframework.kafka.core.KafkaOperations;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.util.backoff.BackOff;
import org.springframework.util.backoff.BackOffExecution;

/**
 * Error handling for every {@code @KafkaListener} (ADR-008 §4): retry with the listed waits (default 1 s, 5 s,
 * 30 s), then publish the message unchanged to {@code <topic>.dlq} with Spring Kafka's {@code kafka_dlt-*} headers
 * (exception, original topic, partition, offset, consumer group) and move on.
 */
public final class DeadLetters {
    public static final String SUFFIX = ".dlq";

    private DeadLetters() {}

    public static DefaultErrorHandler errorHandler(KafkaOperations<?, ?> kafka, List<Duration> waits) {
        // Partition -1: Kafka picks it, so a .dlq topic may have fewer partitions than its source.
        var recoverer = new DeadLetterPublishingRecoverer(kafka,
                (record, ex) -> new TopicPartition(record.topic() + SUFFIX, -1));
        return new DefaultErrorHandler(recoverer, new ListedBackOff(waits));
    }

    /** Waits for each listed duration in turn, then stops (one try per entry after the first). */
    record ListedBackOff(List<Duration> waits) implements BackOff {
        ListedBackOff {
            waits = List.copyOf(waits);
        }

        @Override
        public BackOffExecution start() {
            return new BackOffExecution() {
                private int next;

                @Override
                public long nextBackOff() {
                    return next < waits.size() ? waits.get(next++).toMillis() : STOP;
                }
            };
        }
    }
}
