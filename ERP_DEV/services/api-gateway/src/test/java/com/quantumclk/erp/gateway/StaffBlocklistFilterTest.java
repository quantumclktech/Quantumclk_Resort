package com.quantumclk.erp.gateway;

import org.junit.jupiter.api.Test;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.data.redis.core.ReactiveValueOperations;
import org.springframework.http.HttpStatus;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import reactor.core.publisher.Mono;

import java.security.Principal;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Instant sign-out (D-370) and instant permission changes (2.2-R5 §3.4, D-434), both read in one Redis call.
 * Fail closed (2.0 plan §2B #3/#4): if Redis can't be asked, signed-in staff requests get 503.
 */
class StaffBlocklistFilterTest {

    private static final String SUB = "auth0|1";
    private static final List<String> KEYS = List.of("erp:blocklist:" + SUB, "erp:permchanged:" + SUB);

    private static MockServerWebExchange signedIn(Instant issuedAt) {
        Jwt jwt = Jwt.withTokenValue("t").header("alg", "none").subject(SUB).issuedAt(issuedAt).build();
        Principal p = new JwtAuthenticationToken(jwt);
        return MockServerWebExchange.builder(MockServerHttpRequest.get("/api/v1/admin/employees").build()).principal(p).build();
    }

    /** Redis answering {@code [blocklist value, permchanged value]} for the two keys, nulls for missing keys. */
    @SuppressWarnings("unchecked")
    private static ReactiveStringRedisTemplate redis(Mono<List<String>> answer) {
        ReactiveStringRedisTemplate redis = mock(ReactiveStringRedisTemplate.class);
        ReactiveValueOperations<String, String> ops = mock(ReactiveValueOperations.class);
        when(redis.opsForValue()).thenReturn(ops);
        when(ops.multiGet(anyCollection())).thenReturn(Mono.error(new AssertionError("unexpected keys")));
        when(ops.multiGet(eq(KEYS))).thenReturn(answer);
        return redis;
    }

    private static ReactiveStringRedisTemplate redis(String blocked, String changedAt) {
        return redis(Mono.just(Arrays.asList(blocked, changedAt)));
    }

    private record Result(boolean passed, HttpStatus status, String body) {}

    private static Result run(ReactiveStringRedisTemplate redis, MockServerWebExchange ex) {
        AtomicBoolean passed = new AtomicBoolean();
        new StaffBlocklistFilter(redis).filter(ex, e -> { passed.set(true); return Mono.empty(); }).block();
        if (passed.get()) return new Result(true, null, "");   // passed on: nothing was written
        String body = ex.getResponse().getBodyAsString().blockOptional().orElse("");
        return new Result(passed.get(), (HttpStatus) ex.getResponse().getStatusCode(), body);
    }

    @Test
    void noKeysPass() {
        assertThat(run(redis(null, null), signedIn(Instant.now())).passed()).isTrue();
    }

    @Test
    void aTokenIssuedBeforeThePermissionChangeIs401PermissionsChanged() {
        Instant change = Instant.now();
        Result r = run(redis(null, Long.toString(change.getEpochSecond())), signedIn(change.minusSeconds(30)));
        assertThat(r.passed()).isFalse();
        assertThat(r.status()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(r.body()).contains("PERMISSIONS_CHANGED");
    }

    @Test
    void aTokenIssuedAfterOrInTheSameSecondAsTheChangePasses() {
        Instant change = Instant.now().minusSeconds(60);
        String marker = Long.toString(change.getEpochSecond());
        assertThat(run(redis(null, marker), signedIn(change.plusSeconds(5))).passed()).isTrue();
        assertThat(run(redis(null, marker), signedIn(change)).passed()).isTrue();
    }

    @Test
    void theBlocklistWinsOverAPermissionChange() {
        Instant now = Instant.now();
        Result r = run(redis("deactivated", Long.toString(now.getEpochSecond())), signedIn(now.minusSeconds(30)));
        assertThat(r.passed()).isFalse();
        assertThat(r.status()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(r.body()).contains("ACCOUNT_DISABLED");
    }

    @Test
    void anUnreadableMarkerRefusesTheRequest() {   // fail closed: a value we can't compare is not a pass
        Result r = run(redis(null, "garbage"), signedIn(Instant.now()));
        assertThat(r.passed()).isFalse();
        assertThat(r.body()).contains("PERMISSIONS_CHANGED");
    }

    @Test
    void redisDownIs503ForSignedInStaff() {
        Result r = run(redis(Mono.error(new RedisConnectionFailureException("down"))), signedIn(Instant.now()));
        assertThat(r.passed()).isFalse();
        assertThat(r.status()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
    }

    @Test
    void anonymousRequestsPassWithoutTouchingRedis() {
        ReactiveStringRedisTemplate redis = mock(ReactiveStringRedisTemplate.class);
        AtomicBoolean passed = new AtomicBoolean();
        new StaffBlocklistFilter(redis).filter(MockServerWebExchange.from(MockServerHttpRequest.get("/actuator/health").build()),
                e -> { passed.set(true); return Mono.empty(); }).block();
        assertThat(passed).isTrue();
        verifyNoInteractions(redis);
    }
}
