package com.quantumclk.erp.pms;

import com.quantumclk.erp.pms.shared.SecurityConfig;
import com.quantumclk.erp.security.TokenRules;
import com.quantumclk.erp.security.test.TestTokens;
import com.nimbusds.jose.jwk.RSAKey;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.util.List;
import java.util.UUID;

/**
 * Real PostgreSQL 18 + a local signing key standing in for the Auth0 tenant (same as the other services). The relay is
 * off in tests (application.properties); event tests call it themselves.
 */
@TestConfiguration(proxyBeanMethods = false)
public class TestSupport {

    public static final String STAFF_APP = "erp-web-test";
    static final RSAKey KEY = TestTokens.newKey();

    @Bean
    @ServiceConnection
    PostgreSQLContainer postgres() {
        return new PostgreSQLContainer("postgres:18.7");
    }

    @Bean
    @Primary
    JwtDecoder testStaffDecoder() throws Exception {
        return TestTokens.decoder(KEY, SecurityConfig.STAFF_AUDIENCE, List.of(STAFF_APP));
    }

    /** A staff token from the ERP (erp-web, aud erp-api) with one job role and its permissions. */
    public static String staff(String role, String... permissions) {
        return staffAs("auth0|" + UUID.randomUUID(), 300, role, permissions);
    }

    /** As {@link #staff}, for one user ({@code sub}) and a token that expires after {@code seconds} (2.3-M5 stream tests). */
    public static String staffAs(String sub, long seconds, String role, String... permissions) {
        return TestTokens.sign(TestTokens.claims(sub, SecurityConfig.STAFF_AUDIENCE, STAFF_APP)
                .expirationTime(java.util.Date.from(java.time.Instant.now().plusSeconds(seconds)))
                .claim(SecurityConfig.ROLES_CLAIM, List.of(role))
                .claim(TokenRules.NAME_CLAIM, "Test " + role)   // as staff-login adds it (D-483)
                .claim("permissions", List.of(permissions)).build(), KEY);
    }
}
