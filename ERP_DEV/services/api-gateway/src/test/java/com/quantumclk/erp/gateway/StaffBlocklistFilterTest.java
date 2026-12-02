package com.quantumclk.erp.gateway;

import org.junit.jupiter.api.Test;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import reactor.core.publisher.Mono;

import java.security.Principal;
import java.time.Instant;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Fail closed (2.0 plan §2B #3/#4): if the blocklist can't be checked, signed-in staff requests get 503. */
class StaffBlocklistFilterTest {

    private static MockServerWebExchange signedIn(String sub) {
        Jwt jwt = Jwt.withTokenValue("t").header("alg", "none").subject(sub).issuedAt(Instant.now()).build();
        Principal p = new JwtAuthenticationToken(jwt);
        return MockServerWebExchange.builder(MockServerHttpRequest.get("/api/v1/admin/employees").build()).principal(p).build();
    }

    @Test
    void redisDownIs503ForSignedInStaff() {
        ReactiveStringRedisTemplate redis = mock(ReactiveStringRedisTemplate.class);
        when(redis.hasKey(anyString())).thenReturn(Mono.error(new RedisConnectionFailureException("down")));
        AtomicBoolean passed = new AtomicBoolean();
        MockServerWebExchange ex = signedIn("auth0|1");
        new StaffBlocklistFilter(redis).filter(ex, e -> { passed.set(true); return Mono.empty(); }).block();
        assertThat(passed).isFalse();
        assertThat(ex.getResponse().getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
    }

    @Test
    void anonymousRequestsPassWithoutTouchingRedis() {
        ReactiveStringRedisTemplate redis = mock(ReactiveStringRedisTemplate.class);
        AtomicBoolean passed = new AtomicBoolean();
        new StaffBlocklistFilter(redis).filter(MockServerWebExchange.from(MockServerHttpRequest.get("/actuator/health").build()),
                e -> { passed.set(true); return Mono.empty(); }).block();
        assertThat(passed).isTrue();
    }
}
