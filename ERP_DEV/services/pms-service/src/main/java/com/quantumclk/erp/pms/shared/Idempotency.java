package com.quantumclk.erp.pms.shared;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.sql.Timestamp;
import java.time.Clock;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Saves that a client may retry (ADR-004 §B.5): the key is claimed and the work done in one transaction, so a double
 * click can't save twice; the same key with the same body returns the first answer; with another body, 422.
 */
@Component
public class Idempotency {
    private final JdbcTemplate jdbc;
    private final TransactionTemplate tx;
    private final JsonMapper json;
    private final Clock clock;

    public Idempotency(JdbcTemplate jdbc, TransactionTemplate tx, JsonMapper json, Clock clock) {
        this.jdbc = jdbc;
        this.tx = tx;
        this.json = json;
        this.clock = clock;
    }

    public <T> T run(Actor actor, UUID key, Object request, Class<T> type, Supplier<T> work) {
        String hash = sha256(json.writeValueAsString(request));
        T replay = replay(actor, key, hash, type);
        if (replay != null) return replay;
        try {
            return tx.execute(s -> {
                jdbc.update("INSERT INTO pms.idempotency_key (key, actor_sub, request_hash, created_at) VALUES (?, ?, ?, ?)",
                        key, actor.sub(), hash, Timestamp.from(clock.instant()));
                T result = work.get();
                jdbc.update("UPDATE pms.idempotency_key SET response_json = ?::jsonb WHERE key = ? AND actor_sub = ?",
                        json.writeValueAsString(result), key, actor.sub());
                return result;
            });
        } catch (DuplicateKeyException e) {
            T again = replay(actor, key, hash, type);   // lost a race on the same key
            if (again != null) return again;
            throw e;
        }
    }

    private <T> T replay(Actor actor, UUID key, String hash, Class<T> type) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT request_hash, response_json::text AS response FROM pms.idempotency_key WHERE key = ? AND actor_sub = ?",
                key, actor.sub());
        if (rows.isEmpty()) return null;
        if (!hash.equals(rows.getFirst().get("request_hash")))
            throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "IDEMPOTENCY_MISMATCH", "This Idempotency-Key was already used for a different request.");
        Object response = rows.getFirst().get("response");
        if (response == null) throw new ApiException(HttpStatus.CONFLICT, "CONFLICT", "The same request is still being processed.");
        return json.readValue((String) response, type);
    }

    private static String sha256(String s) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
