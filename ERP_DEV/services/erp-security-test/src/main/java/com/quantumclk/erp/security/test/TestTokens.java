package com.quantumclk.erp.security.test;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.quantumclk.erp.security.TokenRules;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;

import java.time.Instant;
import java.util.Collection;
import java.util.Date;
import java.util.List;
import java.util.UUID;

/**
 * Auth0-shaped tokens signed with a local key, for service tests (2.2-R2). The decoders apply the production rules
 * ({@link TokenRules#validator}), so a test checks the real issuer, audience, azp and expiry rules.
 */
public final class TestTokens {

    /** Stands in for the Auth0 tenant (one issuer for staff and guests, D-369). */
    public static final String ISSUER = "https://test-tenant.example/";

    private TestTokens() { }

    /** A fresh 2048-bit RSA signing key; tests also use a second one Auth0 never published. */
    public static RSAKey newKey() {
        return newKey(UUID.randomUUID().toString());
    }

    public static RSAKey newKey(String keyId) {
        try {
            return new RSAKeyGenerator(2048).keyID(keyId).generate();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    /** Issuer, subject, audience, the app that obtained it (azp), issued now, valid 5 minutes (Auth0's erp-api lifetime). */
    public static JWTClaimsSet.Builder claims(String sub, String audience, String azp) {
        Instant now = Instant.now();
        return new JWTClaimsSet.Builder().issuer(ISSUER).subject(sub).audience(audience).claim("azp", azp)
                .issueTime(Date.from(now)).expirationTime(Date.from(now.plusSeconds(300)));
    }

    /**
     * Adds the staff scope claims the staff-login Action sets from app_metadata.erp_scope (2.2-R3, D-422):
     * a property code and department codes. Leave it out for a token without scope (D-424).
     */
    public static JWTClaimsSet.Builder scoped(JWTClaimsSet.Builder claims, String property, String... departments) {
        return claims.claim(TokenRules.PROPERTY_CLAIM, property).claim(TokenRules.DEPARTMENTS_CLAIM, List.of(departments));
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

    /** A servlet decoder trusting only {@code key}, with the production validator for this audience and apps. */
    public static NimbusJwtDecoder decoder(RSAKey key, String audience, Collection<String> allowedApps) {
        try {
            NimbusJwtDecoder d = NimbusJwtDecoder.withPublicKey(key.toRSAPublicKey()).build();
            d.setJwtValidator(TokenRules.validator(ISSUER, audience, allowedApps));
            return d;
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
