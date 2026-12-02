package com.quantumclk.erp.lead;

import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.MediaType;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.security.web.SecurityFilterChain;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.time.Duration;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Auth0 tokens (2.0-I2, ADR-006). One tenant issuer for everyone; the two worlds are told apart by audience <b>and</b>
 * by {@code azp}, the app that obtained the token (D-369: Auth0 lets any first-party app request any API):
 * <ul>
 *   <li>{@code /api/v1/portal/**}: website guests, aud {@code guest-api}, azp = the website app.
 *       {@code POST /api/v1/portal/inquiries} is also open without a token (anonymous inquiries, 2.6a-L0), but a token
 *       that is sent must be valid: a staff or broken token there is 401.</li>
 *   <li>everything else: staff, aud {@code erp-api}, azp = the staff ERP app.</li>
 * </ul>
 * Claims: job roles in {@code https://goldenhills/roles} → ROLE_x; permissions in {@code permissions} → PERM_x.
 */
@Configuration
@EnableMethodSecurity
public class SecurityConfig {

    public static final String STAFF_AUDIENCE = "erp-api";
    public static final String GUEST_AUDIENCE = "guest-api";
    /** Namespaced claim added by the Auth0 post-login Action staff-login (infra/auth0). */
    public static final String ROLES_CLAIM = "https://goldenhills/roles";
    static final Duration CLOCK_SKEW = Duration.ofSeconds(60);

    /** The gh-guests decoder, wrapped so it never competes with the staff JwtDecoder bean. */
    public record PortalDecoder(JwtDecoder decoder) { }

    @Bean
    PortalDecoder portalDecoder(@Value("${erp.auth0.issuer}") String issuer,
                                @Value("${erp.auth0.guest-clients}") List<String> guestClients) {
        return new PortalDecoder(decoder(issuer, GUEST_AUDIENCE, guestClients));
    }

    @Bean
    @Order(1)
    SecurityFilterChain portal(HttpSecurity http, JsonMapper json, PortalDecoder portal) throws Exception {
        http.securityMatcher("/api/v1/portal/**")
            .csrf(c -> c.disable())   // stateless bearer-token API, no cookies
            .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .authorizeHttpRequests(a -> a
                .requestMatchers(HttpMethod.POST, "/api/v1/portal/inquiries").permitAll()
                .anyRequest().authenticated())
            .oauth2ResourceServer(o -> o
                .jwt(j -> j.decoder(portal.decoder()))
                .authenticationEntryPoint((req, res, e) -> write(res, json, 401, "AUTH_REQUIRED", "Sign in again."))
                .accessDeniedHandler((req, res, e) -> write(res, json, 403, "FORBIDDEN", "You do not have permission to do this.")))
            .exceptionHandling(e -> e
                .authenticationEntryPoint((req, res, ex) -> write(res, json, 401, "AUTH_REQUIRED", "Sign in again.")));
        return http.build();
    }

    @Bean
    JsonMapper jsonMapper() {
        return JsonMapper.builder().findAndAddModules().build();
    }

    @Bean
    @Order(2)
    SecurityFilterChain securityFilterChain(HttpSecurity http, JsonMapper json, JwtDecoder decoder) throws Exception {
        http.csrf(c -> c.disable())
            .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .authorizeHttpRequests(a -> a
                .requestMatchers("/actuator/health/**", "/actuator/health").permitAll()
                // Executive lead performance is for the Sales Admin only (D-137); the controller checks it too.
                .requestMatchers("/api/v1/sales/leads/**").hasRole("ADMIN")
                .anyRequest().authenticated()
            )
            .oauth2ResourceServer(o -> o
                .jwt(j -> j.decoder(decoder).jwtAuthenticationConverter(authenticationConverter()))
                .authenticationEntryPoint((req, res, e) -> write(res, json, 401, "AUTH_REQUIRED", "Sign in again."))
                .accessDeniedHandler((req, res, e) -> write(res, json, 403, "FORBIDDEN", "You do not have permission to do this.")))
            .exceptionHandling(e -> e
                .authenticationEntryPoint((req, res, ex) -> write(res, json, 401, "AUTH_REQUIRED", "Sign in again."))
                .accessDeniedHandler((req, res, ex) -> write(res, json, 403, "FORBIDDEN", "You do not have permission to do this.")));
        return http.build();
    }

    @Bean
    JwtDecoder jwtDecoder(@Value("${erp.auth0.issuer}") String issuer,
                          @Value("${erp.auth0.staff-clients}") List<String> staffClients) {
        return decoder(issuer, STAFF_AUDIENCE, staffClients);
    }

    /** Keys are fetched lazily from the tenant's JWKS, so the service starts without internet. */
    private static NimbusJwtDecoder decoder(String issuer, String audience, List<String> clients) {
        NimbusJwtDecoder d = NimbusJwtDecoder.withJwkSetUri(issuer + ".well-known/jwks.json").build();
        d.setJwtValidator(validator(issuer, audience, clients));
        return d;
    }

    /**
     * Expiry (60 s skew) + issuer (Auth0's has a trailing slash) + audience + azp in the allow-list. An empty allow-list
     * accepts nothing (a missing setting must not open the API). Shared with the tests so they check the real rules.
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

    public static JwtAuthenticationConverter authenticationConverter() {
        JwtAuthenticationConverter c = new JwtAuthenticationConverter();
        c.setJwtGrantedAuthoritiesConverter(jwt -> {
            Collection<GrantedAuthority> out = new ArrayList<>();
            // Auth0: job roles from the post-login Action → ROLE_x; API permissions (RBAC on erp-api) → PERM_x.
            List<String> roles = jwt.getClaimAsStringList(ROLES_CLAIM);
            if (roles != null) {
                roles.forEach(r -> out.add(new SimpleGrantedAuthority("ROLE_" + r)));
            }
            List<String> permissions = jwt.getClaimAsStringList("permissions");
            if (permissions != null) {
                permissions.forEach(p -> out.add(new SimpleGrantedAuthority("PERM_" + p)));
            }
            return out;
        });
        return c;
    }

    private static void write(HttpServletResponse res, JsonMapper json, int status, String code, String message) throws IOException {
        res.setStatus(status);
        res.setContentType(MediaType.APPLICATION_JSON_VALUE);
        json.writeValue(res.getOutputStream(), ApiError.of(code, message, status, CorrelationIdFilter.current()));
    }
}
