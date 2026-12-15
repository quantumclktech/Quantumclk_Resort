package com.quantumclk.erp.guest;

import com.quantumclk.erp.security.test.TestTokens;
import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.quantumclk.erp.guest.identity.GuestIdentity;
import com.quantumclk.erp.guest.security.SecurityConfig;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.UUID;

/**
 * Real PostgreSQL (Testcontainers), a fake Auth0 for members, a recording mail server, and Auth0-shaped tokens signed with a local key
 * but checked with the production rules (issuer, audience, azp, expiry). One tenant issuer for everyone (2.0-I2).
 */
@TestConfiguration(proxyBeanMethods = false)
public class TestSupport {

    public static final String ISSUER = TestTokens.ISSUER;
    /** Client ids allowed per path (test values, src/test/resources/application.properties). */
    public static final String ACCESS_SVC_APP = "access-svc-test";
    public static final String GUEST_APP = "guest-web-test";
    static final RSAKey KEY = TestTokens.newKey();
    public static final FakeGuestIdentity AUTH0 = new FakeGuestIdentity();
    public static final RecordingMail MAIL = new RecordingMail();
    /** Claims the Auth0 guest-login Action adds (2.0-I6a). */
    public static final String NS = "https://goldenhills/";

    @Bean
    @ServiceConnection
    PostgreSQLContainer postgres() {
        return new PostgreSQLContainer("postgres:18.7");
    }

    /** Replaces the JWKS-based decoders: local keys, production validation rules. */
    @Bean
    @Primary
    SecurityConfig.IssuerDecoders testIssuerDecoders() throws JOSEException {
        return new SecurityConfig.IssuerDecoders(
                TestTokens.decoder(KEY, SecurityConfig.STAFF_AUDIENCE, List.of(ACCESS_SVC_APP)),
                TestTokens.decoder(KEY, SecurityConfig.GUEST_AUDIENCE, List.of(GUEST_APP)));
    }

    @Bean
    @Primary
    GuestIdentity fakeGuestIdentity() {
        return AUTH0;
    }

    @Bean
    @Primary
    JavaMailSender recordingMail() {
        return MAIL;
    }

    /** access-service's machine-to-machine token from Auth0 (client credentials, aud erp-api). */
    public static String staff(List<String> permissions) {
        return staffFrom(ACCESS_SVC_APP, permissions);
    }

    /** A machine token obtained by another app (negative tests). */
    public static String staffFrom(String azp, List<String> permissions) {
        return sign(TestTokens.claims(azp + "@clients", SecurityConfig.STAFF_AUDIENCE, azp).claim("gty", "client-credentials")
                .claim("permissions", permissions).build(), KEY);
    }

    /** What the website's access token says about the signer-in (sub + the guest-login Action's claims). */
    public record Guest(String sub, String guestId, String email, Boolean emailVerified, String phone, String sid) {
        /** A member signing in with a WhatsApp code: phone, and the guest_id guest-service stored in Auth0. */
        public static Guest member(String sub, String guestId, String phone, String email, String sid) {
            return new Guest(sub, guestId, email, null, phone, sid);
        }
        /** A website guest who signed in with Google (no guest_id until linked to a member). */
        public static Guest google(String email, String sid) {
            return new Guest("google-oauth2|" + UUID.randomUUID(), null, email, true, null, sid);
        }
    }

    /** A signed-in guest from the website app (aud guest-api). */
    public static String guest(Guest g) {
        return guestFrom(GUEST_APP, g);
    }

    /** A guest-api token obtained by some app (negative tests). */
    public static String guestFrom(String azp, Guest g) {
        var b = TestTokens.claims(g.sub(), SecurityConfig.GUEST_AUDIENCE, azp)
                .claim(NS + "given_name", "Rohan").claim(NS + "family_name", "Sharma");
        if (g.guestId() != null) b.claim(NS + "guest_id", g.guestId());
        if (g.email() != null) b.claim(NS + "email", g.email());
        if (g.emailVerified() != null) b.claim(NS + "email_verified", g.emailVerified());
        if (g.phone() != null) b.claim(NS + "phone", g.phone());
        if (g.sid() != null) b.claim(NS + "sid", g.sid());
        return sign(b.build(), KEY);
    }

    static String sign(JWTClaimsSet claims, RSAKey key) {
        return TestTokens.sign(claims, key);
    }

}
