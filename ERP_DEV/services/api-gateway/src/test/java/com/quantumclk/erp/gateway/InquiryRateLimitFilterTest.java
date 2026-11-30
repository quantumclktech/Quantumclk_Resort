package com.quantumclk.erp.gateway;

import org.junit.jupiter.api.Test;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.data.redis.core.ReactiveValueOperations;
import org.springframework.http.HttpStatus;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import org.springframework.web.server.WebFilterChain;
import reactor.core.publisher.Mono;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Fail closed (2.6a plan D-208): if Redis can't be asked, the public intake is refused, not left unlimited. */
class InquiryRateLimitFilterTest {

    @Test
    @SuppressWarnings("unchecked")
    void redisDownRefusesTheInquiryWith503() {
        ReactiveStringRedisTemplate redis = mock(ReactiveStringRedisTemplate.class);
        ReactiveValueOperations<String, String> ops = mock(ReactiveValueOperations.class);
        when(redis.opsForValue()).thenReturn(ops);
        when(ops.setIfAbsent(anyString(), anyString(), any(Duration.class)))
                .thenReturn(Mono.error(new RedisConnectionFailureException("down")));
        when(ops.increment(anyString())).thenReturn(Mono.error(new RedisConnectionFailureException("down")));

        InquiryRateLimitFilter filter = new InquiryRateLimitFilter(redis, SecurityConfig.clientIpResolver(1), 5, Duration.ofMinutes(10));
        MockServerWebExchange ex = MockServerWebExchange.from(MockServerHttpRequest.post("/api/v1/portal/inquiries").build());
        AtomicBoolean passed = new AtomicBoolean();
        WebFilterChain chain = e -> {
            passed.set(true);
            return Mono.empty();
        };

        filter.filter(ex, chain).block();

        assertThat(passed).isFalse();
        assertThat(ex.getResponse().getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
    }

    @Test
    void otherPathsAndMethodsPassWithoutTouchingRedis() {
        ReactiveStringRedisTemplate redis = mock(ReactiveStringRedisTemplate.class);
        InquiryRateLimitFilter filter = new InquiryRateLimitFilter(redis, SecurityConfig.clientIpResolver(1), 5, Duration.ofMinutes(10));
        AtomicBoolean passed = new AtomicBoolean();
        filter.filter(MockServerWebExchange.from(MockServerHttpRequest.get("/api/v1/portal/inquiries/me").build()),
                e -> { passed.set(true); return Mono.empty(); }).block();
        assertThat(passed).isTrue();
    }
}
