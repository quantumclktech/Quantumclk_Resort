package com.quantumclk.erp.access.security;

import com.quantumclk.erp.access.web.ApiError;
import com.quantumclk.erp.access.web.CorrelationIdFilter;
import com.quantumclk.erp.security.Authorities;
import com.quantumclk.erp.security.SecurityErrors;
import com.quantumclk.erp.security.TokenRules;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.web.SecurityFilterChain;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.util.Collection;
import java.util.List;

/**
 * Every request: valid Auth0 JWT (2.0-I2, ADR-006) with aud=erp-api and azp = the staff ERP app, else 401; permission
 * checks via {@code @PreAuthorize("hasAuthority('PERM_x')")}, else 403 (AUTHENTICATION.md §3, §5 step 4).
 * Staff and guests share one tenant issuer, so audience + azp keep them apart (D-369).
 */
@Configuration
@EnableMethodSecurity
public class SecurityConfig {

    public static final String AUDIENCE = TokenRules.STAFF_AUDIENCE;
    /** Members and guests (website): tokens carry aud guest-api (MEMBER-LOGIN.md). */
    public static final String GUEST_AUDIENCE = TokenRules.GUEST_AUDIENCE;
    /** Namespaced claim added by the Auth0 post-login Action staff-login (infra/auth0). */
    public static final String ROLES_CLAIM = TokenRules.ROLES_CLAIM;

    /** The guest decoder for /api/v1/portal/**, wrapped so it never competes with the staff JwtDecoder bean. */
    public record PortalDecoder(JwtDecoder decoder) { }

    /**
     * /api/v1/portal/**: only website tokens (aud guest-api, azp = website app). A staff token fails the audience check
     * there (401), and a member token fails the staff chain below (401). Handled first.
     */
    @Bean
    @org.springframework.core.annotation.Order(1)
    SecurityFilterChain portal(HttpSecurity http, JsonMapper json, PortalDecoder portal) throws Exception {
        http.securityMatcher("/api/v1/portal/**")
            .csrf(c -> c.disable())
            .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .authorizeHttpRequests(a -> a.anyRequest().authenticated())
            .oauth2ResourceServer(o -> o
                .jwt(j -> j.decoder(portal.decoder()))
                .authenticationEntryPoint((req, res, e) -> write(res, json, 401, "AUTH_REQUIRED", "Sign in again."))
                .accessDeniedHandler((req, res, e) -> write(res, json, 403, "FORBIDDEN", "You do not have permission to do this.")))
            .exceptionHandling(e -> e
                .authenticationEntryPoint((req, res, ex) -> write(res, json, 401, "AUTH_REQUIRED", "Sign in again.")))
            .headers(Customizer.withDefaults());
        return http.build();
    }

    @Bean
    PortalDecoder portalDecoder(@Value("${erp.auth0.issuer}") String issuer,
                                @Value("${erp.auth0.guest-clients}") List<String> guestClients) {
        return new PortalDecoder(decoder(issuer, GUEST_AUDIENCE, guestClients));
    }

    @Bean
    @org.springframework.core.annotation.Order(2)
    SecurityFilterChain api(HttpSecurity http, JsonMapper json) throws Exception {
        http.csrf(c -> c.disable()) // stateless bearer-token API, no cookies
            .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .authorizeHttpRequests(a -> a
                .requestMatchers("/actuator/health/**").permitAll()
                .anyRequest().authenticated())
            .oauth2ResourceServer(o -> o
                .jwt(j -> j.jwtAuthenticationConverter(authenticationConverter()))
                .authenticationEntryPoint((req, res, e) -> write(res, json, 401, "AUTH_REQUIRED", "Sign in again."))
                .accessDeniedHandler((req, res, e) -> write(res, json, 403, "FORBIDDEN", "You do not have permission to do this.")))
            .exceptionHandling(e -> e
                .authenticationEntryPoint((req, res, ex) -> write(res, json, 401, "AUTH_REQUIRED", "Sign in again."))
                .accessDeniedHandler((req, res, ex) -> write(res, json, 403, "FORBIDDEN", "You do not have permission to do this.")))
            .headers(Customizer.withDefaults());
        return http.build();
    }

    /** Keys are fetched lazily from the tenant's JWKS, so startup doesn't depend on Auth0 being reachable. */
    @Bean
    JwtDecoder jwtDecoder(@Value("${erp.auth0.issuer}") String issuer,
                          @Value("${erp.auth0.staff-clients}") List<String> staffClients) {
        return decoder(issuer, AUDIENCE, staffClients);
    }

    private static NimbusJwtDecoder decoder(String issuer, String audience, List<String> clients) {
        return TokenRules.decoder(issuer, audience, clients);
    }

    /** The shared token rules (erp-security, 2.2-R2); kept here so the tests check the real rules. */
    public static OAuth2TokenValidator<Jwt> validator(String issuer, String audience, Collection<String> allowedClients) {
        return TokenRules.validator(issuer, audience, allowedClients);
    }

    /** Auth0: job roles → ROLE_x (display only), permissions → PERM_x (erp-security {@link Authorities}). */
    public static JwtAuthenticationConverter authenticationConverter() {
        return Authorities.converter();
    }

    private static void write(HttpServletResponse res, JsonMapper json, int status, String code, String message) throws IOException {
        SecurityErrors.write(res, json, BODY, status, code, message);
    }

    /** This service's error body (api.md §1) with the request's correlation id. */
    static final SecurityErrors.ErrorBody BODY = (code, message, status) -> ApiError.of(code, message, status, CorrelationIdFilter.current());
}
