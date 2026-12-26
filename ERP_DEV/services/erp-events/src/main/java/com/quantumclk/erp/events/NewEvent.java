package com.quantumclk.erp.events;

import java.util.Objects;

/**
 * An event to write to the outbox (ADR-008 §2, §5). {@code payload} is serialised to JSON: ids and codes only,
 * never personal data (ADR-004 §B.6). {@code aggregateId} becomes the Kafka key, so events of one aggregate stay
 * in order.
 */
public record NewEvent(String topic, String aggregateType, String aggregateId, String type, int version,
                       Object payload, String correlationId) {
    public NewEvent {
        Objects.requireNonNull(topic, "topic");
        Objects.requireNonNull(aggregateType, "aggregateType");
        Objects.requireNonNull(aggregateId, "aggregateId");
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(payload, "payload");
        if (version < 1) throw new IllegalArgumentException("version must be 1 or more");
    }
}
