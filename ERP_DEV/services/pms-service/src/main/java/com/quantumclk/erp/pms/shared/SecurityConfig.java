package com.quantumclk.erp.pms.shared;

import com.quantumclk.erp.security.Authorities;
import com.quantumclk.erp.security.SecurityErrors;
import com.quantumclk.erp.security.TokenRules;
import jakarta.servlet.DispatcherType;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.web.SecurityFilterChain;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.util.List;

/**
 * Staff tokens only (Auth0 erp-api, azp = the staff ERP app; ADR-006, D-369). Every API call needs a token; each
 * endpoint checks its permission with {@code @PreAuthorize} (ADR-007 §1, EndpointRulesTest). Health is open.
 */
@Configuration
@EnableMethodSecurity
public class SecurityConfig {

    public static final String STAFF_AUDIENCE = TokenRules.STAFF_AUDIENCE;
    public static final String ROLES_CLAIM = TokenRules.ROLES_CLAIM;

    @Bean
    JsonMapper jsonMapper() {
        return JsonMapper.builder().findAndAddModules().build();
    }

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http, JsonMapper json, JwtDecoder decoder) throws Exception {
        http.csrf(c -> c.disable())   // stateless bearer-token API, no cookies
            .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .authorizeHttpRequests(a -> a
                .requestMatchers("/actuator/health/**", "/actuator/health").permitAll()
                // The live board stream (2.3-M5) finishes on an async dispatch; the request itself was already checked.
                .dispatcherTypeMatchers(DispatcherType.ASYNC).permitAll()
                .anyRequest().authenticated())
            .oauth2ResourceServer(o -> o
                .jwt(j -> j.decoder(decoder).jwtAuthenticationConverter(Authorities.converter()))
                .authenticationEntryPoint((req, res, e) -> write(res, json, 401, "AUTH_REQUIRED", "Sign in again."))
                .accessDeniedHandler((req, res, e) -> write(res, json, 403, "FORBIDDEN", "You do not have permission to do this.")))
            .exceptionHandling(e -> e
                .authenticationEntryPoint((req, res, ex) -> write(res, json, 401, "AUTH_REQUIRED", "Sign in again."))
                .accessDeniedHandler((req, res, ex) -> write(res, json, 403, "FORBIDDEN", "You do not have permission to do this.")));
        return http.build();
    }

    /** Keys are fetched lazily from the tenant's JWKS, so the service starts without internet. */
    @Bean
    JwtDecoder jwtDecoder(@Value("${erp.auth0.issuer}") String issuer,
                          @Value("${erp.auth0.staff-clients}") List<String> staffClients) {
        return TokenRules.decoder(issuer, STAFF_AUDIENCE, staffClients);
    }

    private static void write(HttpServletResponse res, JsonMapper json, int status, String code, String message) throws IOException {
        SecurityErrors.write(res, json, BODY, status, code, message);
    }

    /** This service's error body (api.md §1) with the request's correlation id. */
    static final SecurityErrors.ErrorBody BODY = (code, message, status) -> ApiError.of(code, message, status, CorrelationIdFilter.current());
}
