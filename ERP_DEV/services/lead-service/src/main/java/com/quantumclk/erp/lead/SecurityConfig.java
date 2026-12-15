package com.quantumclk.erp.lead;

import com.quantumclk.erp.security.Authorities;
import com.quantumclk.erp.security.SecurityErrors;
import com.quantumclk.erp.security.TokenRules;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.security.web.SecurityFilterChain;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.util.*;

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

    public static final String STAFF_AUDIENCE = TokenRules.STAFF_AUDIENCE;
    public static final String GUEST_AUDIENCE = TokenRules.GUEST_AUDIENCE;
    /** Namespaced claim added by the Auth0 post-login Action staff-login (infra/auth0). */
    public static final String ROLES_CLAIM = TokenRules.ROLES_CLAIM;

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
                // Executive lead performance (Sales Performance, D-137): permission leads.report, ADMIN only until
                // SALES_ADMIN exists (D-420). The controller checks it too.
                .requestMatchers("/api/v1/sales/leads/**").hasAuthority("PERM_leads.report")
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
        return TokenRules.decoder(issuer, audience, clients);
    }

    /** The shared token rules (erp-security, 2.2-R2); kept here so the tests check the real rules. */
    public static OAuth2TokenValidator<Jwt> validator(String issuer, String audience, Collection<String> allowedClients) {
        return TokenRules.validator(issuer, audience, allowedClients);
    }

    /** Job roles → ROLE_x (display only), permissions → PERM_x (erp-security {@link Authorities}). */
    public static JwtAuthenticationConverter authenticationConverter() {
        return Authorities.converter();
    }

    private static void write(HttpServletResponse res, JsonMapper json, int status, String code, String message) throws IOException {
        SecurityErrors.write(res, json, BODY, status, code, message);
    }

    /** This service's error body (api.md §1) with the request's correlation id. */
    static final SecurityErrors.ErrorBody BODY = (code, message, status) -> ApiError.of(code, message, status, CorrelationIdFilter.current());
}
