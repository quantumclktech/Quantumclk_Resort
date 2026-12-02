package com.quantumclk.erp.lead;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.UUID;

/**
 * Real PostgreSQL 18 + a local signing key standing in for the Auth0 tenant. Tokens have Auth0's shape: one issuer for
 * everyone, audience erp-api or guest-api, azp = the app that asked, permissions in "permissions", job roles in
 * "https://goldenhills/roles". The decoders use the production validator rules.
 */
@TestConfiguration(proxyBeanMethods = false)
public class TestSupport {

    public static final String ISSUER = "https://test-tenant.example/";
    public static final String STAFF_APP = "erp-web-test";
    public static final String GUEST_APP = "guest-web-test";
    static final RSAKey KEY = generate();
    static final RSAKey OTHER_KEY = generate();

    @Bean
    @ServiceConnection
    PostgreSQLContainer postgres() {
        return new PostgreSQLContainer("postgres:18.7");
    }

    @Bean
    @Primary
    JwtDecoder testStaffDecoder() throws Exception {
        NimbusJwtDecoder d = NimbusJwtDecoder.withPublicKey(KEY.toRSAPublicKey()).build();
        d.setJwtValidator(SecurityConfig.validator(ISSUER, SecurityConfig.STAFF_AUDIENCE, List.of(STAFF_APP)));
        return d;
    }

    @Bean
    @Primary
    SecurityConfig.PortalDecoder testPortalDecoder() throws Exception {
        NimbusJwtDecoder d = NimbusJwtDecoder.withPublicKey(KEY.toRSAPublicKey()).build();
        d.setJwtValidator(SecurityConfig.validator(ISSUER, SecurityConfig.GUEST_AUDIENCE, List.of(GUEST_APP)));
        return new SecurityConfig.PortalDecoder(d);
    }

    /** A signed-in website guest (guest-web, aud guest-api). Auth0 subjects look like "sms|…" or "google-oauth2|…". */
    public static String guest(String sub) {
        return sign(claims(sub, SecurityConfig.GUEST_AUDIENCE, GUEST_APP).build(), KEY);
    }

    /** A staff token from the ERP (erp-web, aud erp-api) with one job role and its permissions. */
    public static String staff(String role, String... permissions) {
        return sign(claims("auth0|" + UUID.randomUUID(), SecurityConfig.STAFF_AUDIENCE, STAFF_APP)
                .claim(SecurityConfig.ROLES_CLAIM, List.of(role))
                .claim("permissions", List.of(permissions)).build(), KEY);
    }

    /** Any token shape, for negative tests (wrong app, wrong audience, wrong issuer). */
    public static JWTClaimsSet.Builder claims(String sub, String audience, String azp) {
        Instant now = Instant.now();
        return new JWTClaimsSet.Builder().issuer(ISSUER).subject(sub).audience(audience).claim("azp", azp)
                .issueTime(Date.from(now)).expirationTime(Date.from(now.plusSeconds(300)));
    }

    static String sign(JWTClaimsSet claims, RSAKey key) {
        try {
            SignedJWT jwt = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.RS256).keyID(key.getKeyID()).build(), claims);
            jwt.sign(new RSASSASigner(key));
            return jwt.serialize();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static RSAKey generate() {
        try {
            return new RSAKeyGenerator(2048).keyID(UUID.randomUUID().toString()).generate();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
