package com.quantumclk.erp.events;

import java.time.Duration;
import java.util.List;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * {@code erp.events.*} (ADR-008). Defaults match the ADR; a service only sets {@code schema} if its outbox tables
 * live in a named schema (pms-service: {@code pms}).
 */
@ConfigurationProperties("erp.events")
public record ErpEventsProperties(
        @DefaultValue("") String schema,
        @DefaultValue Relay relay,
        @DefaultValue("7d") Duration outboxRetention,
        @DefaultValue Consumer consumer) {

    public record Relay(
            @DefaultValue("true") boolean enabled,
            @DefaultValue("500ms") Duration interval,
            @DefaultValue("100") int batchSize,
            @DefaultValue("10s") Duration sendTimeout) {}

    public record Consumer(@DefaultValue({"1s", "5s", "30s"}) List<Duration> backoff) {}
}
