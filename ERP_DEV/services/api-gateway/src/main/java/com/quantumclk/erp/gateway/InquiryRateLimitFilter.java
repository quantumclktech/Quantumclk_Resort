package com.quantumclk.erp.gateway;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.gateway.support.ipresolver.RemoteAddressResolver;
import org.springframework.core.Ordered;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.WebFilterChain;
import reactor.core.publisher.Mono;

import java.time.Duration;

/**
 * Stricter limit for the public website inquiry form (2.6a-L0, D-208): at most {@code limit} POSTs to
 * {@code /api/v1/portal/inquiries} per visitor IP per {@code window} (default 5 per 10 minutes), on top of the general
 * per-second limit. A fixed window counted in Redis. <b>Fails closed</b>: if Redis can't be asked the inquiry is refused
 * (503) instead of letting a bot flood the sales queue; the website then shows the desk phone number.
 */
@Component
public class InquiryRateLimitFilter implements WebFilter, Ordered {

    static final String PATH = "/api/v1/portal/inquiries";
    private static final Logger log = LoggerFactory.getLogger(InquiryRateLimitFilter.class);

    private final ReactiveStringRedisTemplate redis;
    private final RemoteAddressResolver clientIp;
    private final long limit;
    private final Duration window;

    @Autowired
    public InquiryRateLimitFilter(ReactiveStringRedisTemplate redis, RemoteAddressResolver clientIp,
                                  @Value("${erp.gateway.inquiry-rate.limit}") long limit,
                                  @Value("${erp.gateway.inquiry-rate.window}") Duration window) {
        this.redis = redis;
        this.clientIp = clientIp;
        this.limit = limit;
        this.window = window;
    }

    /** After the correlation id and security filters, before routing. */
    @Override
    public int getOrder() {
        return 0;
    }

    private enum Decision { ALLOW, OVER_LIMIT, NO_REDIS }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
        var req = exchange.getRequest();
        String path = req.getPath().pathWithinApplication().value();
        if (req.getMethod() != HttpMethod.POST || !(path.equals(PATH) || path.equals(PATH + "/"))) {
            return chain.filter(exchange);
        }
        String key = "rl:inquiry:" + SecurityConfig.clientHost(clientIp, exchange);
        var ops = redis.opsForValue();
        // The window starts with the first inquiry: the key is created with its expiry, then counted.
        Mono<Decision> decision = ops.setIfAbsent(key, "0", window)
                .then(ops.increment(key))
                .map(n -> n <= limit ? Decision.ALLOW : Decision.OVER_LIMIT)
                .onErrorResume(e -> {
                    log.error("Inquiry rate limit unavailable (Redis): refusing the inquiry. {}", e.toString());
                    return Mono.just(Decision.NO_REDIS);
                });
        return decision.flatMap(d -> switch (d) {
            case ALLOW -> chain.filter(exchange);
            case OVER_LIMIT -> SecurityConfig.error(exchange, HttpStatus.TOO_MANY_REQUESTS, "RATE_LIMITED",
                    "Too many inquiries from this connection. Please try again later or call the resort.");
            case NO_REDIS -> SecurityConfig.error(exchange, HttpStatus.SERVICE_UNAVAILABLE, "SERVICE_UNAVAILABLE",
                    "Online inquiries are briefly unavailable. Please try again later or call the resort.");
        });
    }
}
