package com.quantumclk.erp.gateway;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.WebFilterChain;
import reactor.core.publisher.Mono;

import java.time.Instant;
import java.util.List;

/**
 * Instant sign-out of deactivated employees (2.0 plan §2B #3, R-004). When access-service deactivates someone it blocks
 * them in Auth0, revokes their sessions and writes {@code erp:blocklist:<auth0 user id>} to Redis with a TTL of at least
 * the access-token lifetime + skew (6 minutes; 2.0-I4). The gateway refuses every request carrying that user's token
 * at once instead of letting the last token work for up to 5 minutes.
 * <p><b>Instant permission changes</b> (2.2-R5 plan §3.4, D-434): after a role change, a department change or a Reset
 * OTP, access-service writes {@code erp:permchanged:<auth0 user id>} = the change time (epoch seconds, same 6-minute
 * TTL). A token issued before that second gets 401 {@code PERMISSIONS_CHANGED}; the web app then signs in again and
 * gets the new roles, permissions and scope. A token from the same second passes (a window under a second, accepted).
 * Both keys are read in one Redis call; the blocklist wins.
 * <p><b>Fails closed</b> (§2B #4): if Redis can't be asked, signed-in staff requests get 503, and a marker that can't be
 * read as a time refuses the token. That also makes every {@code /api/v1/admin/**} request fail closed. Requests
 * without a staff token (website, health) are not checked.
 */
@Component
public class StaffBlocklistFilter implements WebFilter, Ordered {

    public static final String KEY_PREFIX = "erp:blocklist:";
    public static final String PERM_CHANGED_PREFIX = "erp:permchanged:";
    private static final Logger log = LoggerFactory.getLogger(StaffBlocklistFilter.class);

    private final ReactiveStringRedisTemplate redis;

    public StaffBlocklistFilter(ReactiveStringRedisTemplate redis) {
        this.redis = redis;
    }

    /** After Spring Security (order -100) has put the token on the exchange; before routing. */
    @Override
    public int getOrder() {
        return -10;
    }

    private enum Decision { ALLOW, BLOCKED, PERMISSIONS_CHANGED, NO_REDIS }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
        return exchange.getPrincipal()
                .filter(JwtAuthenticationToken.class::isInstance)
                .map(p -> ((JwtAuthenticationToken) p).getToken())
                .flatMap(jwt -> redis.opsForValue()
                        .multiGet(List.of(KEY_PREFIX + jwt.getSubject(), PERM_CHANGED_PREFIX + jwt.getSubject()))
                        .map(values -> decide(jwt, values.get(0), values.get(1)))
                        .onErrorResume(e -> {
                            log.error("Blocklist unavailable (Redis): refusing the request. {}", e.toString());
                            return Mono.just(Decision.NO_REDIS);
                        }))
                .defaultIfEmpty(Decision.ALLOW)
                .flatMap(d -> switch (d) {
                    case ALLOW -> chain.filter(exchange);
                    case BLOCKED -> SecurityConfig.error(exchange, HttpStatus.UNAUTHORIZED, "ACCOUNT_DISABLED",
                            "This account has been disabled. Please contact your administrator.");
                    case PERMISSIONS_CHANGED -> SecurityConfig.error(exchange, HttpStatus.UNAUTHORIZED, "PERMISSIONS_CHANGED",
                            "Your access has changed. Please sign in again.");
                    case NO_REDIS -> SecurityConfig.error(exchange, HttpStatus.SERVICE_UNAVAILABLE, "SERVICE_UNAVAILABLE",
                            "The ERP is briefly unavailable. Please try again in a minute.");
                });
    }

    private static Decision decide(Jwt jwt, String blocked, String changedAt) {
        if (blocked != null) return Decision.BLOCKED;
        if (changedAt == null) return Decision.ALLOW;
        Instant issued = jwt.getIssuedAt();
        try {
            return issued != null && issued.getEpochSecond() >= Long.parseLong(changedAt.strip())
                    ? Decision.ALLOW : Decision.PERMISSIONS_CHANGED;
        } catch (NumberFormatException e) {
            log.warn("Unreadable permission-change marker for a staff user: refusing the token.");
            return Decision.PERMISSIONS_CHANGED;
        }
    }
}
