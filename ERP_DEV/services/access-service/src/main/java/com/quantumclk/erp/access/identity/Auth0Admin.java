package com.quantumclk.erp.access.identity;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.util.UriComponentsBuilder;

import java.net.http.HttpClient;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

/**
 * Auth0 Management API with the access-service machine app (client credentials; 2.0-I4, ADR-006). Only the calls proven
 * by the I4 spike with the app's minimal permissions (infra/auth0 clientGrants). The secret stays in this process; it is
 * never logged or returned (AUTHENTICATION §1 rule 4).
 */
@Component
public class Auth0Admin implements IdentityAdmin {

    static final String CONNECTION = "staff-db";
    /** Invite link lifetime (2.0 plan §2A): 72 hours, single use. */
    static final int TICKET_TTL_SECONDS = 259_200;
    private static final ParameterizedTypeReference<List<Map<String, Object>>> LIST = new ParameterizedTypeReference<>() { };
    private static final ParameterizedTypeReference<Map<String, Object>> MAP = new ParameterizedTypeReference<>() { };
    private static final SecureRandom RANDOM = new SecureRandom();
    /** The ERP API's identifier (infra/auth0/tenant/tenant.yaml resourceServers): where temporary grants live (D-455). */
    static final String ERP_API = "erp-api";

    private final RestClient http;
    private final String api;
    private final String tokenUrl;
    private final String audience;
    private final String clientId;
    private final String clientSecret;
    private final String webUrl;
    private final Map<String, String> roleIds = new ConcurrentHashMap<>();
    private String token;
    private Instant tokenExpires = Instant.EPOCH;

    public Auth0Admin(@Value("${erp.auth0.issuer}") String issuer,
                      @Value("${erp.auth0.access-client-id}") String clientId,
                      @Value("${erp.auth0.access-client-secret}") String clientSecret,
                      @Value("${erp.web.url}") String webUrl) {
        // JDK HttpClient: the Management API needs PATCH, which HttpURLConnection (SimpleClientHttpRequestFactory) can't send.
        JdkClientHttpRequestFactory f = new JdkClientHttpRequestFactory(HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(Duration.ofSeconds(3)).build());
        f.setReadTimeout(Duration.ofSeconds(15));
        this.http = RestClient.builder().requestFactory(f).build();
        this.api = issuer + "api/v2";
        this.audience = issuer + "api/v2/";
        this.tokenUrl = issuer + "oauth/token";
        this.clientId = clientId;
        this.clientSecret = clientSecret;
        this.webUrl = webUrl.endsWith("/") ? webUrl : webUrl + "/";
    }

    @Override
    public String createUser(NewUser u) {
        return call(() -> {
            try {
                // A random password nobody knows: the employee sets their own through the setup link.
                Map<String, Object> body = Map.of("connection", CONNECTION, "email", u.email(), "given_name", u.firstName(),
                        "family_name", u.lastName(), "name", (u.firstName() + " " + u.lastName()).strip(),
                        "password", randomPassword(), "email_verified", false, "verify_email", false,
                        "app_metadata", Map.of("erp_status", "INVITED"));
                Map<String, Object> created = http.post().uri(api + "/users").headers(h -> h.setBearerAuth(token()))
                        .contentType(MediaType.APPLICATION_JSON).body(body).retrieve().body(MAP);
                return String.valueOf(created.get("user_id"));
            } catch (HttpClientErrorException.Conflict e) {
                throw new Conflict("Email already exists in the identity system.");
            }
        });
    }

    @Override
    public Optional<UserState> findByEmail(String email) {
        return call(() -> {
            List<Map<String, Object>> users = http.get().uri(api + "/users-by-email?email={e}", email)
                    .headers(h -> h.setBearerAuth(token())).retrieve().body(LIST);
            return users == null ? Optional.<UserState>empty()
                    : users.stream().filter(x -> String.valueOf(x.get("user_id")).startsWith("auth0|")).findFirst().map(Auth0Admin::state);
        });
    }

    @Override
    public Optional<UserState> getUser(String id) {
        return call(() -> {
            try {
                return Optional.of(state(http.get().uri(api + "/users/{id}", id).headers(h -> h.setBearerAuth(token()))
                        .retrieve().body(MAP)));
            } catch (HttpClientErrorException.NotFound e) {
                return Optional.<UserState>empty();
            }
        });
    }

    @Override
    public void assignRole(String userId, String role) {
        String roleId = roleId(role);
        call(() -> http.post().uri(api + "/users/{id}/roles", userId).headers(h -> h.setBearerAuth(token()))
                .contentType(MediaType.APPLICATION_JSON).body(Map.of("roles", List.of(roleId))).retrieve().toBodilessEntity());
    }

    @Override
    public String setupLink(String userId, String email) {
        // result_url: the one ERP sign-in page with the email filled in (2.0 plan §2A step 3/5).
        String back = UriComponentsBuilder.fromUriString(webUrl).queryParam("login_hint", email).encode().toUriString();
        Map<String, Object> ticket = call(() -> http.post().uri(api + "/tickets/password-change").headers(h -> h.setBearerAuth(token()))
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("user_id", userId, "result_url", back, "ttl_sec", TICKET_TTL_SECONDS, "mark_email_as_verified", true))
                .retrieve().body(MAP));
        return String.valueOf(ticket.get("ticket"));
    }

    @Override
    public void resetMfa(String userId) {
        // Needs delete:authentication_methods on the access-service machine app (D-394, spike 2026-12-11).
        call(() -> http.delete().uri(api + "/users/{id}/authentication-methods", userId).headers(h -> h.setBearerAuth(token()))
                .retrieve().toBodilessEntity());
    }

    @Override
    public void updateName(String userId, String firstName, String lastName) {
        call(() -> http.patch().uri(api + "/users/{id}", userId).headers(h -> h.setBearerAuth(token()))
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("given_name", firstName, "family_name", lastName, "name", (firstName + " " + lastName).strip()))
                .retrieve().toBodilessEntity());
    }

    @Override
    public void setScope(String userId, String property, List<String> departments) {
        // Auth0 merges app_metadata at the top level only: erp_scope is replaced as a whole, erp_status is kept.
        Map<String, Object> scope = Map.of("property", property, "departments", List.copyOf(departments));
        call(() -> http.patch().uri(api + "/users/{id}", userId).headers(h -> h.setBearerAuth(token()))
                .contentType(MediaType.APPLICATION_JSON).body(Map.of("app_metadata", Map.of("erp_scope", scope)))
                .retrieve().toBodilessEntity());
    }

    @Override
    public void setEnabled(String userId, boolean enabled) {
        // erp_status lets the post-login Action refuse a disabled employee even if "blocked" were missed (D-366/I3).
        Map<String, Object> metadata = new HashMap<>();
        metadata.put("erp_status", enabled ? null : "DISABLED");
        call(() -> http.patch().uri(api + "/users/{id}", userId).headers(h -> h.setBearerAuth(token()))
                .contentType(MediaType.APPLICATION_JSON).body(Map.of("blocked", !enabled, "app_metadata", metadata))
                .retrieve().toBodilessEntity());
    }

    @Override
    public void logout(String userId) {
        call(() -> {
            http.delete().uri(api + "/users/{id}/sessions", userId).headers(h -> h.setBearerAuth(token())).retrieve().toBodilessEntity();
            http.delete().uri(api + "/users/{id}/refresh-tokens", userId).headers(h -> h.setBearerAuth(token())).retrieve().toBodilessEntity();
            return null;
        });
    }

    @Override
    public void replaceJobRole(String userId, String role, Collection<String> jobRoles) {
        call(() -> {
            List<Map<String, Object>> current = http.get().uri(api + "/users/{id}/roles", userId)
                    .headers(h -> h.setBearerAuth(token())).retrieve().body(LIST);
            List<Object> remove = current == null ? List.of() : current.stream()
                    .filter(r -> jobRoles.contains(r.get("name")) && !role.equals(r.get("name"))).map(r -> r.get("id")).toList();
            if (!remove.isEmpty()) {
                http.method(HttpMethod.DELETE).uri(api + "/users/{id}/roles", userId).headers(h -> h.setBearerAuth(token()))
                        .contentType(MediaType.APPLICATION_JSON).body(Map.of("roles", remove)).retrieve().toBodilessEntity();
            }
            return null;
        });
        assignRole(userId, role);
    }

    @Override
    public void addPermissions(String userId, Collection<String> permissions) {
        // Needs update:users (checked on the dev tenant in the 2.2-R6b slice 1 spike: 201).
        call(() -> http.post().uri(api + "/users/{id}/permissions", userId).headers(h -> h.setBearerAuth(token()))
                .contentType(MediaType.APPLICATION_JSON).body(permissionBody(permissions)).retrieve().toBodilessEntity());
    }

    @Override
    public void removePermissions(String userId, Collection<String> permissions) {
        call(() -> http.method(HttpMethod.DELETE).uri(api + "/users/{id}/permissions", userId).headers(h -> h.setBearerAuth(token()))
                .contentType(MediaType.APPLICATION_JSON).body(permissionBody(permissions)).retrieve().toBodilessEntity());
    }

    @Override
    public java.util.Set<String> directPermissions(String userId) {
        // Lists role and direct permissions with their sources; 100 is far above any user's (20 permissions in the catalogue).
        List<Map<String, Object>> all = call(() -> http.get().uri(api + "/users/{id}/permissions?per_page=100", userId)
                .headers(h -> h.setBearerAuth(token())).retrieve().body(LIST));
        if (all == null) return java.util.Set.of();
        return all.stream()
                .filter(p -> ERP_API.equals(p.get("resource_server_identifier")))
                .filter(p -> p.get("sources") instanceof List<?> src && src.stream()
                        .anyMatch(x -> x instanceof Map<?, ?> m && "DIRECT".equals(m.get("source_type"))))
                .map(p -> String.valueOf(p.get("permission_name")))
                .collect(java.util.stream.Collectors.toUnmodifiableSet());
    }

    private static Map<String, Object> permissionBody(Collection<String> permissions) {
        return Map.of("permissions", permissions.stream()
                .map(p -> Map.of("resource_server_identifier", ERP_API, "permission_name", p)).toList());
    }

    /** Role ids by name, cached: the roles themselves come from infra/auth0 and don't change at runtime. */
    private String roleId(String role) {
        return roleIds.computeIfAbsent(role, name -> call(() -> {
            List<Map<String, Object>> found = http.get().uri(api + "/roles?name_filter={n}", name)
                    .headers(h -> h.setBearerAuth(token())).retrieve().body(LIST);
            return found == null ? null : found.stream().filter(r -> name.equals(r.get("name")))
                    .map(r -> String.valueOf(r.get("id"))).findFirst()
                    .orElseThrow(() -> new IllegalStateException("Role " + name + " is missing in the Auth0 tenant (infra/auth0)"));
        }));
    }

    private synchronized String token() {
        if (Instant.now().isBefore(tokenExpires)) return token;
        Map<String, Object> t = http.post().uri(tokenUrl).contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("grant_type", "client_credentials", "client_id", clientId, "client_secret", clientSecret, "audience", audience))
                .retrieve().body(MAP);
        token = String.valueOf(t.get("access_token"));
        tokenExpires = Instant.now().plusSeconds(((Number) t.get("expires_in")).longValue() - 30);
        return token;
    }

    private <T> T call(Supplier<T> action) {
        try {
            return action.get();
        } catch (ResourceAccessException | HttpServerErrorException e) {
            throw new Unavailable("Identity system unavailable", e);
        } catch (HttpClientErrorException e) {
            if (e.getStatusCode().isSameCodeAs(HttpStatusCode.valueOf(401)) || e.getStatusCode().isSameCodeAs(HttpStatusCode.valueOf(429))) {
                synchronized (this) { tokenExpires = Instant.EPOCH; } // stale token or rate limit: try again later
                throw new Unavailable("Identity system refused the service call", e);
            }
            if (e.getStatusCode().isSameCodeAs(HttpStatusCode.valueOf(403))) {
                // A missing Management API grant (tenant config): treated like any upstream failure, so callers answer
                // 502 UPSTREAM_FAILED / retry later instead of a bare 500 (Q-210, D-405).
                throw new Unavailable("Identity system denied the service call (missing grant?)", e);
            }
            throw e;
        }
    }

    private static UserState state(Map<String, Object> u) {
        Object logins = u.get("logins_count");
        return new UserState(String.valueOf(u.get("user_id")), (String) u.get("email"), !Boolean.TRUE.equals(u.get("blocked")),
                Boolean.TRUE.equals(u.get("email_verified")), logins instanceof Number n ? n.intValue() : 0,
                u.get("last_password_reset") instanceof String t ? java.time.Instant.parse(t) : null); // set when the invite link is used
    }

    private static String randomPassword() {
        byte[] b = new byte[24];
        RANDOM.nextBytes(b);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(b) + "Aa1!";
    }
}
