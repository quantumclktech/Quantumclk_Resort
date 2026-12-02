package com.quantumclk.erp.gateway;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.WebFilterChain;
import reactor.core.publisher.Mono;

/**
 * Instant sign-out of deactivated employees (2.0 plan §2B #3, R-004). When access-service deactivates someone it blocks
 * them in Auth0, revokes their sessions and writes {@code erp:blocklist:<auth0 user id>} to Redis with a TTL of at least
 * the access-token lifetime + skew (6 minutes; 2.0-I4). The gateway refuses every request carrying that user's token
 * at once instead of letting the last token work for up to 5 minutes.
 * <p><b>Fails closed</b> (§2B #4): if Redis can't be asked, signed-in staff requests get 503. That also makes every
 * {@code /api/v1/admin/**} request fail closed. Requests without a staff token (website, health) are not checked.
 */
@Component
public class StaffBlocklistFilter implements WebFilter, Ordered {

    public static final String KEY_PREFIX = "erp:blocklist:";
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

    private enum Decision { ALLOW, BLOCKED, NO_REDIS }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
        return exchange.getPrincipal()
                .filter(JwtAuthenticationToken.class::isInstance)
                .map(p -> ((JwtAuthenticationToken) p).getToken().getSubject())
                .flatMap(sub -> redis.hasKey(KEY_PREFIX + sub)
                        .map(blocked -> Boolean.TRUE.equals(blocked) ? Decision.BLOCKED : Decision.ALLOW)
                        .onErrorResume(e -> {
                            log.error("Blocklist unavailable (Redis): refusing the request. {}", e.toString());
                            return Mono.just(Decision.NO_REDIS);
                        }))
                .defaultIfEmpty(Decision.ALLOW)
                .flatMap(d -> switch (d) {
                    case ALLOW -> chain.filter(exchange);
                    case BLOCKED -> SecurityConfig.error(exchange, HttpStatus.UNAUTHORIZED, "ACCOUNT_DISABLED",
                            "This account has been disabled. Please contact your administrator.");
                    case NO_REDIS -> SecurityConfig.error(exchange, HttpStatus.SERVICE_UNAVAILABLE, "SERVICE_UNAVAILABLE",
                            "The ERP is briefly unavailable. Please try again in a minute.");
                });
    }
}
