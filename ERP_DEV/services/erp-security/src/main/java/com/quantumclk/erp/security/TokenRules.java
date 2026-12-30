package com.quantumclk.erp.security;

import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtIssuerValidator;
import org.springframework.security.oauth2.jwt.JwtTimestampValidator;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;

import java.time.Duration;
import java.util.Collection;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Which Auth0 tokens a service accepts (ADR-006, AUTHENTICATION.md §5 step 4). Staff and guests share one tenant
 * issuer and any first-party app may request any API, so audience <b>and</b> {@code azp} keep them apart (D-369).
 */
public final class TokenRules {

    /** Staff ERP API (and access-service's machine-to-machine calls). */
    public static final String STAFF_AUDIENCE = "erp-api";
    /** Website guests and members (MEMBER-LOGIN.md). */
    public static final String GUEST_AUDIENCE = "guest-api";
    /** Namespaced claim added by the Auth0 post-login Action staff-login (infra/auth0). */
    public static final String ROLES_CLAIM = "https://goldenhills/roles";
    /** Auth0 RBAC permissions of erp-api (token dialect access_token_authz). */
    public static final String PERMISSIONS_CLAIM = "permissions";
    /** Property code of the staff member (D-422), added by staff-login from app_metadata.erp_scope (2.2-R3). */
    public static final String PROPERTY_CLAIM = "https://goldenhills/property_id";
    /** Department codes of the staff member (D-422), added by staff-login from app_metadata.erp_scope (2.2-R3). */
    public static final String DEPARTMENTS_CLAIM = "https://goldenhills/departments";
    /** The staff member's full name for histories and audit labels (D-483), added by staff-login; absent on older tokens. */
    public static final String NAME_CLAIM = "https://goldenhills/name";
    public static final Duration CLOCK_SKEW = Duration.ofSeconds(60);

    private TokenRules() { }

    /**
     * Expiry/not-before (60 s skew) + issuer (Auth0's ends with a slash) + audience + {@code azp} in the allow-list.
     * An empty allow-list accepts nothing, so a missing setting never opens the API.
     */
    public static OAuth2TokenValidator<Jwt> validator(String issuer, String audience, Collection<String> allowedClients) {
        Set<String> clients = allowedClients.stream().map(String::trim).filter(c -> !c.isEmpty()).collect(Collectors.toSet());
        return new DelegatingOAuth2TokenValidator<>(
                new JwtTimestampValidator(CLOCK_SKEW),
                new JwtIssuerValidator(issuer),
                jwt -> jwt.getAudience() != null && jwt.getAudience().contains(audience)
                        ? OAuth2TokenValidatorResult.success()
                        : OAuth2TokenValidatorResult.failure(new OAuth2Error("invalid_token", "aud must contain " + audience, null)),
                jwt -> clients.contains(jwt.getClaimAsString("azp"))
                        ? OAuth2TokenValidatorResult.success()
                        : OAuth2TokenValidatorResult.failure(new OAuth2Error("invalid_token", "token was not issued to an allowed app", null)));
    }

    /** Servlet decoder. Keys are fetched lazily from the tenant's JWKS, so a service starts without reaching Auth0. */
    public static NimbusJwtDecoder decoder(String issuer, String audience, Collection<String> allowedClients) {
        NimbusJwtDecoder d = NimbusJwtDecoder.withJwkSetUri(jwksUri(issuer)).build();
        d.setJwtValidator(validator(issuer, audience, allowedClients));
        return d;
    }

    public static String jwksUri(String issuer) {
        return issuer + ".well-known/jwks.json";
    }
}
