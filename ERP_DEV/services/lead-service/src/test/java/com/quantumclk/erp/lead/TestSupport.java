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
import java.util.Map;
import java.util.UUID;

/** Real PostgreSQL 18 + local signing keys; the decoders use the production validator rules. */
@TestConfiguration(proxyBeanMethods = false)
public class TestSupport {

    public static final String STAFF_ISSUER = "http://test-keycloak/realms/gh-staff";
    public static final String GUEST_ISSUER = "http://test-keycloak/realms/gh-guests";
    static final RSAKey STAFF_KEY = generate();
    static final RSAKey GUEST_KEY = generate();

    @Bean
    @ServiceConnection
    PostgreSQLContainer postgres() {
        return new PostgreSQLContainer("postgres:18.7");
    }

    @Bean
    @Primary
    JwtDecoder testStaffDecoder() throws Exception {
        NimbusJwtDecoder d = NimbusJwtDecoder.withPublicKey(STAFF_KEY.toRSAPublicKey()).build();
        d.setJwtValidator(SecurityConfig.validator(STAFF_ISSUER, SecurityConfig.STAFF_AUDIENCE));
        return d;
    }

    @Bean
    @Primary
    SecurityConfig.PortalDecoder testPortalDecoder() throws Exception {
        NimbusJwtDecoder d = NimbusJwtDecoder.withPublicKey(GUEST_KEY.toRSAPublicKey()).build();
        d.setJwtValidator(SecurityConfig.validator(GUEST_ISSUER, SecurityConfig.GUEST_AUDIENCE));
        return new SecurityConfig.PortalDecoder(d);
    }

    /** A signed-in guest as the landing page sends it (gh-guests, aud guest-api). */
    public static String guest(String sub) {
        Instant now = Instant.now();
        return sign(new JWTClaimsSet.Builder().issuer(GUEST_ISSUER).subject(sub).audience(SecurityConfig.GUEST_AUDIENCE)
                .claim("azp", "guest-web").claim("email_verified", true)
                .issueTime(Date.from(now)).expirationTime(Date.from(now.plusSeconds(300))).build(), GUEST_KEY);
    }

    /** A staff token (gh-staff, aud erp-api) with one job role. */
    public static String staff(String role) {
        Instant now = Instant.now();
        return sign(new JWTClaimsSet.Builder().issuer(STAFF_ISSUER).subject(UUID.randomUUID().toString())
                .audience(SecurityConfig.STAFF_AUDIENCE)
                .claim("realm_access", Map.of("roles", List.of(role)))
                .issueTime(Date.from(now)).expirationTime(Date.from(now.plusSeconds(300))).build(), STAFF_KEY);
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
