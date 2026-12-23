package com.quantumclk.erp.gateway;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webtestclient.autoconfigure.AutoConfigureWebTestClient;
import org.springframework.context.annotation.Import;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.reactive.server.WebTestClient;

import java.time.Duration;
import java.util.UUID;

/**
 * Instant sign-out of a deactivated employee (2.0 plan §2B #3): access-service puts the user id on a Redis blocklist
 * (2.0-I4); the gateway refuses that user's requests at once, without waiting up to 5 minutes for the token to expire.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "erp.auth0.issuer=" + GatewayTestSupport.ISSUER, "erp.auth0.staff-clients=" + GatewayTestSupport.STAFF_APP,
        "spring.data.redis.password="})
@AutoConfigureWebTestClient
@Import(GatewayTestSupport.class)
class StaffBlocklistTest {

    @DynamicPropertySource
    static void downstream(DynamicPropertyRegistry r) {
        r.add("ACCESS_SERVICE_URL", () -> "http://localhost:" + GatewayTestSupport.DOWNSTREAM.port());
        r.add("LEAD_SERVICE_URL", () -> "http://localhost:" + GatewayTestSupport.DOWNSTREAM.port());
    }

    @Autowired WebTestClient web;
    @Autowired ReactiveStringRedisTemplate redis;

    @Test
    void aBlocklistedEmployeeIsRefusedAtOnceAndOthersPass() {
        String blocked = "auth0|" + UUID.randomUUID();
        String other = "auth0|" + UUID.randomUUID();
        redis.opsForValue().set(StaffBlocklistFilter.KEY_PREFIX + blocked, "deactivated", Duration.ofMinutes(6)).block();

        web.get().uri("/api/v1/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + GatewayTestSupport.token("erp-api", GatewayTestSupport.STAFF_APP, blocked))
                .exchange().expectStatus().isUnauthorized()
                .expectBody().jsonPath("$.code").isEqualTo("ACCOUNT_DISABLED");
        web.get().uri("/api/v1/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + GatewayTestSupport.token("erp-api", GatewayTestSupport.STAFF_APP, other))
                .exchange().expectStatus().isOk();
    }

    /** 2.2-R5 §3.4 (D-434): access-service marks a permission change; tokens issued before it are refused. */
    @Test
    void aTokenOlderThanAPermissionChangeIsRefusedAndANewerOnePasses() {
        String changed = "auth0|" + UUID.randomUUID();
        String earlier = "auth0|" + UUID.randomUUID();
        long now = java.time.Instant.now().getEpochSecond();
        redis.opsForValue().set(StaffBlocklistFilter.PERM_CHANGED_PREFIX + changed, Long.toString(now + 30), Duration.ofMinutes(6)).block();
        redis.opsForValue().set(StaffBlocklistFilter.PERM_CHANGED_PREFIX + earlier, Long.toString(now - 600), Duration.ofMinutes(6)).block();

        web.get().uri("/api/v1/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + GatewayTestSupport.token("erp-api", GatewayTestSupport.STAFF_APP, changed))
                .exchange().expectStatus().isUnauthorized()
                .expectBody().jsonPath("$.code").isEqualTo("PERMISSIONS_CHANGED");
        web.get().uri("/api/v1/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + GatewayTestSupport.token("erp-api", GatewayTestSupport.STAFF_APP, earlier))
                .exchange().expectStatus().isOk();
    }

    @Test
    void publicWebsitePathsAreNotChecked() {
        web.post().uri("/api/v1/portal/inquiries").contentType(MediaType.APPLICATION_JSON)
                .header("X-Forwarded-For", "203.0.113.77, 172.17.0.1").bodyValue("{}")
                .exchange().expectStatus().isOk();
    }
}
