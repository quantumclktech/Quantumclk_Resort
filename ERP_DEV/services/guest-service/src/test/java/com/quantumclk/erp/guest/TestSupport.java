package com.quantumclk.erp.guest;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.quantumclk.erp.guest.keycloak.GuestIdentity;
import com.quantumclk.erp.guest.security.SecurityConfig;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.UUID;

/**
 * Real PostgreSQL (Testcontainers), a fake guest identity provider, and Auth0-shaped tokens signed with a local key
 * but checked with the production rules (issuer, audience, azp, expiry). One tenant issuer for everyone (2.0-I2).
 */
@TestConfiguration(proxyBeanMethods = false)
public class TestSupport {

    public static final String ISSUER = "https://test-tenant.example/";
    /** Client ids allowed per path (test values, src/test/resources/application.properties). */
    public static final String ACCESS_SVC_APP = "access-svc-test";
    public static final String GUEST_APP = "guest-web-test";
    static final RSAKey KEY = generate();
    public static final FakeGuestIdentity KC = new FakeGuestIdentity();

    @Bean
    @ServiceConnection
    PostgreSQLContainer postgres() {
        return new PostgreSQLContainer("postgres:18.7");
    }

    /** Replaces the JWKS-based decoders: local keys, production validation rules. */
    @Bean
    @Primary
    SecurityConfig.IssuerDecoders testIssuerDecoders() throws JOSEException {
        NimbusJwtDecoder staff = NimbusJwtDecoder.withPublicKey(KEY.toRSAPublicKey()).build();
        staff.setJwtValidator(SecurityConfig.validator(ISSUER, SecurityConfig.STAFF_AUDIENCE, List.of(ACCESS_SVC_APP)));
        NimbusJwtDecoder guest = NimbusJwtDecoder.withPublicKey(KEY.toRSAPublicKey()).build();
        guest.setJwtValidator(SecurityConfig.validator(ISSUER, SecurityConfig.GUEST_AUDIENCE, List.of(GUEST_APP)));
        return new SecurityConfig.IssuerDecoders(staff, guest);
    }

    @Bean
    @Primary
    GuestIdentity fakeGuestIdentity() {
        return KC;
    }

    /** access-service's machine-to-machine token from Auth0 (client credentials, aud erp-api). */
    public static String staff(List<String> permissions) {
        return staffFrom(ACCESS_SVC_APP, permissions);
    }

    /** A machine token obtained by another app (negative tests). */
    public static String staffFrom(String azp, List<String> permissions) {
        Instant now = Instant.now();
        return sign(new JWTClaimsSet.Builder().issuer(ISSUER).subject(azp + "@clients")
                .audience("erp-api").claim("azp", azp).claim("gty", "client-credentials")
                .issueTime(Date.from(now)).expirationTime(Date.from(now.plusSeconds(300)))
                .claim("permissions", permissions).build(), KEY);
    }

    /** A signed-in guest from the website app (aud guest-api). The sub stays UUID-shaped until the I6 key migration. */
    public static String guest(UUID sub, String email) {
        return guest(sub, email, "session-1");
    }

    /** sid: the session the token belongs to (one sign-in). */
    public static String guest(UUID sub, String email, String sid) {
        return guestFrom(GUEST_APP, sub, email, sid);
    }

    /** A guest-api token obtained by some app (negative tests). */
    public static String guestFrom(String azp, UUID sub, String email, String sid) {
        Instant now = Instant.now();
        return sign(new JWTClaimsSet.Builder().issuer(ISSUER).subject(sub.toString()).audience("guest-api")
                .claim("azp", azp).claim("sid", sid).claim("email", email).claim("given_name", "Rohan").claim("family_name", "Sharma")
                .claim("email_verified", true).issueTime(Date.from(now)).expirationTime(Date.from(now.plusSeconds(300))).build(), KEY);
    }

    static String sign(JWTClaimsSet claims, RSAKey key) {
        try {
            SignedJWT jwt = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.RS256).keyID(key.getKeyID()).build(), claims);
            jwt.sign(new RSASSASigner(key));
            return jwt.serialize();
        } catch (JOSEException e) {
            throw new IllegalStateException(e);
        }
    }

    private static RSAKey generate() {
        try {
            return new RSAKeyGenerator(2048).keyID(UUID.randomUUID().toString()).generate();
        } catch (JOSEException e) {
            throw new IllegalStateException(e);
        }
    }
}
