package com.quantumclk.erp.access.security;

import com.quantumclk.erp.access.web.ApiError;
import com.quantumclk.erp.access.web.CorrelationIdFilter;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.MediaType;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtIssuerValidator;
import org.springframework.security.oauth2.jwt.JwtTimestampValidator;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.web.SecurityFilterChain;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Every request: valid Auth0 JWT (2.0-I2, ADR-006) with aud=erp-api and azp = the staff ERP app, else 401; permission
 * checks via {@code @PreAuthorize("hasAuthority('PERM_x')")}, else 403 (AUTHENTICATION.md §3, §5 step 4).
 * Staff and guests share one tenant issuer, so audience + azp keep them apart (D-369).
 */
@Configuration
@EnableMethodSecurity
public class SecurityConfig {

    public static final String AUDIENCE = "erp-api";
    /** Members and guests (website): tokens carry aud guest-api (MEMBER-LOGIN.md). */
    public static final String GUEST_AUDIENCE = "guest-api";
    /** Namespaced claim added by the Auth0 post-login Action staff-login (infra/auth0). */
    public static final String ROLES_CLAIM = "https://goldenhills/roles";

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
    static final Duration CLOCK_SKEW = Duration.ofSeconds(60);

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
        NimbusJwtDecoder d = NimbusJwtDecoder.withJwkSetUri(issuer + ".well-known/jwks.json").build();
        d.setJwtValidator(validator(issuer, audience, clients));
        return d;
    }

    /**
     * Expiry/not-before (60 s skew) + issuer + audience + azp in the allow-list (empty list = nothing accepted, so a
     * missing setting never opens the API). Shared with the tests so they check the real rules.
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

    /** Auth0: job roles (https://goldenhills/roles, from the post-login Action) → ROLE_x; permissions → PERM_x. */
    public static JwtAuthenticationConverter authenticationConverter() {
        JwtAuthenticationConverter c = new JwtAuthenticationConverter();
        c.setJwtGrantedAuthoritiesConverter(jwt -> {
            Collection<GrantedAuthority> out = new ArrayList<>();
            list(jwt, ROLES_CLAIM).forEach(r -> out.add(new SimpleGrantedAuthority("ROLE_" + r)));
            list(jwt, "permissions").forEach(p -> out.add(new SimpleGrantedAuthority("PERM_" + p)));
            return out;
        });
        return c;
    }

    private static List<String> list(Jwt jwt, String claim) {
        List<String> v = jwt.getClaimAsStringList(claim);
        return v != null ? v : List.of();
    }

    private static void write(HttpServletResponse res, JsonMapper json, int status, String code, String message) throws IOException {
        res.setStatus(status);
        res.setContentType(MediaType.APPLICATION_JSON_VALUE);
        json.writeValue(res.getOutputStream(), ApiError.of(code, message, status, CorrelationIdFilter.current()));
    }
}
