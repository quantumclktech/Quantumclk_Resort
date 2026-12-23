package com.quantumclk.erp.access.identity;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;

/**
 * Instant permission changes (2.2-R5 plan §3.4, D-434, replacing the D-223 perm_version claim). After a role change, a
 * department change or a Reset OTP, writes {@code erp:permchanged:<auth0 user id>} = the change time in epoch seconds.
 * The gateway's StaffBlocklistFilter refuses any token of that user issued before it (401 PERMISSIONS_CHANGED), so the
 * old roles, permissions or scope stop at the next call instead of working for up to 5 more minutes. Key and TTL must
 * match the gateway.
 */
@Component
public class PermissionChanges {

    static final String KEY_PREFIX = "erp:permchanged:";
    /** Access token 5 minutes + 60 s clock skew, as the blocklist: after that every older token is dead anyway. */
    static final Duration TTL = Duration.ofMinutes(6);
    private static final Logger log = LoggerFactory.getLogger(PermissionChanges.class);

    private final StringRedisTemplate redis;

    PermissionChanges(StringRedisTemplate redis) {
        this.redis = redis;
    }

    /**
     * Best effort, like the blocklist: Auth0 has already changed the user and ended their sessions, so a Redis failure
     * only means the last token keeps its old permissions until it expires (≤ 5 min). It must not undo the change.
     */
    public void mark(String userId) {
        try {
            redis.opsForValue().set(KEY_PREFIX + userId, Long.toString(Instant.now().getEpochSecond()), TTL);
        } catch (RuntimeException e) {
            log.warn("Permission-change marker write failed; the last token keeps its old permissions until it expires. {}", e.toString());
        }
    }
}
