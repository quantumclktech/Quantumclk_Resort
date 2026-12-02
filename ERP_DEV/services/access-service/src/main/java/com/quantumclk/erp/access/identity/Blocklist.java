package com.quantumclk.erp.access.identity;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;

/**
 * Writes a deactivated employee to the gateway's blocklist (D-370): their last access token is refused at once instead
 * of working for up to 5 more minutes. Key and TTL must match the gateway's StaffBlocklistFilter.
 */
@Component
public class Blocklist {

    static final String KEY_PREFIX = "erp:blocklist:";
    /** Access token 5 minutes + 60 s clock skew: after that the token is dead anyway. */
    static final Duration TTL = Duration.ofMinutes(6);
    private static final Logger log = LoggerFactory.getLogger(Blocklist.class);

    private final StringRedisTemplate redis;

    Blocklist(StringRedisTemplate redis) {
        this.redis = redis;
    }

    /**
     * Best effort: the account is already blocked in Auth0 and its sessions revoked, so a Redis failure only means the
     * last token works until it expires (≤ 5 min). It must not undo or hide the deactivation.
     */
    public void add(String userId) {
        try {
            redis.opsForValue().set(KEY_PREFIX + userId, "deactivated", TTL);
        } catch (RuntimeException e) {
            log.warn("Blocklist write failed for a deactivated employee; their last token stays valid until it expires. {}", e.toString());
        }
    }
}
