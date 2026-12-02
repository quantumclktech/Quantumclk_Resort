package com.quantumclk.erp.access;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.quantumclk.erp.access.security.SecurityConfig;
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
 * Real PostgreSQL 18 + a local signing key standing in for the Auth0 tenant (2.0-I2). One issuer for staff and guests;
 * apps told apart by audience + azp (D-369). The decoders use the production validator rules.
 */
@TestConfiguration(proxyBeanMethods = false)
public class TestSupport {

    public static final String ISSUER = "https://test-tenant.example/";
    /** Client ids allowed per API (test values, src/test/resources/application.properties). */
    public static final String STAFF_APP = "erp-web-test";
    public static final String GUEST_APP = "guest-web-test";
    static final RSAKey KEY = generate();
    static final RSAKey OTHER_KEY = generate();

    @Bean
    @Primary
    SecurityConfig.PortalDecoder testPortalDecoder() throws Exception {
        NimbusJwtDecoder d = NimbusJwtDecoder.withPublicKey(KEY.toRSAPublicKey()).build();
        d.setJwtValidator(SecurityConfig.validator(ISSUER, SecurityConfig.GUEST_AUDIENCE, List.of(GUEST_APP)));
        return new SecurityConfig.PortalDecoder(d);
    }

    /** A signed-in member as the website sends it (aud guest-api). The sub stays UUID-shaped until the I6 key migration. */
    public static String guest(UUID sub) {
        Instant now = Instant.now();
        return sign(new JWTClaimsSet.Builder().issuer(ISSUER).subject(sub.toString()).audience("guest-api")
                .claim("azp", GUEST_APP).claim("email_verified", true)
                .issueTime(Date.from(now)).expirationTime(Date.from(now.plusSeconds(300))).build(), KEY);
    }

    @Bean
    @ServiceConnection
    PostgreSQLContainer postgres() {
        return new PostgreSQLContainer("postgres:18.7");
    }

    @Bean
    @Primary
    JwtDecoder testJwtDecoder() throws Exception {
        NimbusJwtDecoder d = NimbusJwtDecoder.withPublicKey(KEY.toRSAPublicKey()).build();
        d.setJwtValidator(SecurityConfig.validator(ISSUER, SecurityConfig.AUDIENCE, List.of(STAFF_APP)));
        return d;
    }

    /** A valid, individual PAN derived from a seed: the same seed always gives the same PAN (D-139). */
    public static String pan(String seed) {
        int n = Math.abs(seed.hashCode() % 1_000_000_000);
        return "ABCP" + (char) ('A' + n / 10_000 % 26) + String.format("%04d", n % 10_000) + (char) ('A' + n / 260_000 % 26);
    }

    /**
     * A staff token as Auth0 issues it for the ERP (aud erp-api, azp = the ERP app, job roles in
     * https://goldenhills/roles, permissions in "permissions"); override any claim with the builder. The sub stays
     * UUID-shaped until the I4 employee id migration.
     */
    public static JWTClaimsSet.Builder claims(UUID sub, List<String> roles, List<String> permissions) {
        Instant now = Instant.now();
        return new JWTClaimsSet.Builder()
                .issuer(ISSUER).subject(sub.toString()).audience("erp-api").claim("azp", STAFF_APP)
                .issueTime(Date.from(now)).expirationTime(Date.from(now.plusSeconds(300)))
                .claim(SecurityConfig.ROLES_CLAIM, roles)
                .claim("permissions", permissions);
    }

    public static String sign(JWTClaimsSet claims) {
        return sign(claims, KEY);
    }

    public static String sign(JWTClaimsSet claims, RSAKey key) {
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
