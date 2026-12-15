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
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.mail.javamail.JavaMailSender;
import com.quantumclk.erp.access.identity.IdentityAdmin;
import org.mockito.Mockito;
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
    /** Shared fakes: no test ever calls Auth0, a mail server or Redis (2.0-I4). */
    public static final FakeIdentity IDENTITY = new FakeIdentity();
    public static final RecordingMail MAIL = new RecordingMail();
    @SuppressWarnings("unchecked")
    public static final ValueOperations<String, String> REDIS = Mockito.mock(ValueOperations.class);

    @Bean
    @Primary
    IdentityAdmin fakeIdentity() {
        return IDENTITY;
    }

    @Bean
    @Primary
    JavaMailSender recordingMail() {
        return MAIL;
    }

    /** Named like Boot's own bean so the real Redis template isn't created; blocklist writes land in {@link #REDIS}. */
    @Bean
    @Primary
    StringRedisTemplate stringRedisTemplate() {
        StringRedisTemplate t = Mockito.mock(StringRedisTemplate.class);
        Mockito.when(t.opsForValue()).thenReturn(REDIS);
        return t;
    }

    @Bean
    @Primary
    SecurityConfig.PortalDecoder testPortalDecoder() throws Exception {
        NimbusJwtDecoder d = NimbusJwtDecoder.withPublicKey(KEY.toRSAPublicKey()).build();
        d.setJwtValidator(SecurityConfig.validator(ISSUER, SecurityConfig.GUEST_AUDIENCE, List.of(GUEST_APP)));
        return new SecurityConfig.PortalDecoder(d);
    }

    /**
     * A signed-in member as the website sends it (aud guest-api): Auth0 sub of the WhatsApp-code account, and our guest
     * id in the claim the guest-login Action adds (D-378).
     */
    public static String guest(UUID guestId) {
        return guestToken("sms|" + UUID.randomUUID().toString().replace("-", "").substring(0, 24), guestId == null ? null : guestId.toString());
    }

    /** A website token with any sub and guest_id claim (null = no claim), for negative tests. */
    public static String guestToken(String sub, String guestIdClaim) {
        Instant now = Instant.now();
        var b = new JWTClaimsSet.Builder().issuer(ISSUER).subject(sub).audience("guest-api")
                .claim("azp", GUEST_APP).issueTime(Date.from(now)).expirationTime(Date.from(now.plusSeconds(300)));
        if (guestIdClaim != null) b.claim("https://goldenhills/guest_id", guestIdClaim);
        return sign(b.build(), KEY);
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
        return claims(sub.toString(), roles, permissions);
    }

    /**
     * By default the sign-in includes a fresh OTP ({@code https://goldenhills/mfa_time} now, as the Auth0 staff-login
     * Action sets it), so risky actions pass the step-up check (D-191, Q-211); override it to test the refusal.
     */
    public static JWTClaimsSet.Builder claims(String sub, List<String> roles, List<String> permissions) {
        Instant now = Instant.now();
        return new JWTClaimsSet.Builder()
                .issuer(ISSUER).subject(sub).audience("erp-api").claim("azp", STAFF_APP)
                .claim(com.quantumclk.erp.access.security.StepUp.MFA_TIME_CLAIM, now.getEpochSecond())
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
