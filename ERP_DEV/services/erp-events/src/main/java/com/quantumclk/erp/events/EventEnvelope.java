package com.quantumclk.erp.events;

import java.time.Instant;
import java.util.UUID;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * The JSON every event travels in (ADR-008 §5). Written and read field by field, so the wire format doesn't change
 * with mapper settings: {@code occurredAt} is always ISO-8601 UTC text.
 */
public record EventEnvelope(UUID eventId, String type, int version, Instant occurredAt, String aggregateType,
                            String aggregateId, String correlationId, JsonNode payload) {

    public String toJson(JsonMapper json) {
        ObjectNode n = json.createObjectNode();
        n.put("eventId", eventId.toString());
        n.put("type", type);
        n.put("version", version);
        n.put("occurredAt", occurredAt.toString());
        n.put("aggregateType", aggregateType);
        n.put("aggregateId", aggregateId);
        if (correlationId == null) n.putNull("correlationId"); else n.put("correlationId", correlationId);
        n.set("payload", payload);
        return json.writeValueAsString(n);
    }

    public static EventEnvelope fromJson(JsonMapper json, String text) {
        JsonNode n = json.readTree(text);
        JsonNode corr = n.get("correlationId");
        return new EventEnvelope(
                UUID.fromString(n.required("eventId").asString()),
                n.required("type").asString(),
                n.required("version").asInt(),
                Instant.parse(n.required("occurredAt").asString()),
                n.required("aggregateType").asString(),
                n.required("aggregateId").asString(),
                corr == null || corr.isNull() ? null : corr.asString(),
                n.required("payload"));
    }
}
