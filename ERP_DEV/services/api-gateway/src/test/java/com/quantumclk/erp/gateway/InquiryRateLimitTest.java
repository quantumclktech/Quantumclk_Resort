package com.quantumclk.erp.gateway;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webtestclient.autoconfigure.AutoConfigureWebTestClient;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.reactive.server.WebTestClient;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Public inquiry intake limit (2.6a-L0, D-208): N per client IP per window, the client IP taken from X-Forwarded-For
 * at the trusted proxy hop. Here: 3 per 10 minutes, 2 trusted hops (tunnel → Caddy → gateway, as in dev/staging).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "erp.auth0.issuer=" + GatewayTestSupport.ISSUER, "erp.auth0.staff-clients=" + GatewayTestSupport.STAFF_APP,
        "spring.data.redis.password=",
        "INQUIRY_RATE_LIMIT=3", "INQUIRY_RATE_WINDOW=PT10M", "TRUSTED_PROXY_HOPS=2"})
@AutoConfigureWebTestClient
@Import(GatewayTestSupport.class)
class InquiryRateLimitTest {

    @DynamicPropertySource
    static void downstream(DynamicPropertyRegistry r) {
        r.add("LEAD_SERVICE_URL", () -> "http://localhost:" + GatewayTestSupport.DOWNSTREAM.port());
    }

    @Autowired WebTestClient web;

    /** A fresh public IP per test, so tests don't share buckets in the one Redis. */
    private static String ip() {
        int n = Math.abs(UUID.randomUUID().hashCode());
        return "203." + (n % 250) + "." + (n / 250 % 250) + "." + (n / 62500 % 250);
    }

    /** As Caddy forwards it: whatever the client/tunnel sent, then the tunnel's private address appended. */
    private int submit(String xForwardedFor) {
        return web.post().uri("/api/v1/portal/inquiries").contentType(MediaType.APPLICATION_JSON)
                .header("X-Forwarded-For", xForwardedFor).bodyValue("{}")
                .exchange().returnResult(String.class).getStatus().value();
    }

    @Test
    void fourthInquiryFromOneClientIs429AndOtherClientsAreNotAffected() {
        String a = ip();
        List<Integer> codes = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            codes.add(submit(a + ", 172.17.0.1"));
        }
        assertThat(codes).containsExactly(200, 200, 200, 429);

        // Another visitor behind the same proxy has their own bucket (before this fix they all shared one).
        assertThat(submit(ip() + ", 172.17.0.1")).isEqualTo(200);
    }

    @Test
    void the429HasTheSharedErrorShape() {
        String a = ip();
        for (int i = 0; i < 3; i++) {
            submit(a + ", 172.17.0.1");
        }
        web.post().uri("/api/v1/portal/inquiries").contentType(MediaType.APPLICATION_JSON)
                .header("X-Forwarded-For", a + ", 172.17.0.1").bodyValue("{}")
                .exchange().expectStatus().isEqualTo(429)
                .expectBody().jsonPath("$.code").isEqualTo("RATE_LIMITED").jsonPath("$.correlationId").exists();
    }

    @Test
    void aSpoofedLeftmostAddressDoesNotGiveANewBucket() {
        String real = ip();
        for (int i = 0; i < 3; i++) {
            assertThat(submit("198.51.100." + i + ", " + real + ", 172.17.0.1")).isEqualTo(200);
        }
        assertThat(submit("198.51.100.99, " + real + ", 172.17.0.1")).isEqualTo(429);
    }

    @Test
    void readingOwnInquiriesIsNotCountedAgainstTheIntakeLimit() {
        String a = ip();
        for (int i = 0; i < 5; i++) {
            int s = web.get().uri("/api/v1/portal/inquiries/me").header("X-Forwarded-For", a + ", 172.17.0.1")
                    .exchange().returnResult(String.class).getStatus().value();
            assertThat(s).isEqualTo(200);
        }
        assertThat(submit(a + ", 172.17.0.1")).isEqualTo(200);
    }
}
