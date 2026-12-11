package com.quantumclk.erp.guest.identity;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.util.UriComponentsBuilder;

import java.net.http.HttpClient;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Auth0 Management API with the guest-service machine app (client credentials; 2.0-I6a, D-380). Permissions: read,
 * create and update users and their app_metadata, nothing else (no delete). Only the calls proven in the I6a spike on
 * the dev tenant (DEVLOG 2026-12-10). The secret stays in this process; it is never logged or returned.
 */
@Component
public class Auth0GuestIdentity implements GuestIdentity {

    static final String CONNECTION = "sms";
    private static final ParameterizedTypeReference<List<Map<String, Object>>> LIST = new ParameterizedTypeReference<>() { };
    private static final ParameterizedTypeReference<Map<String, Object>> MAP = new ParameterizedTypeReference<>() { };

    private final RestClient http;
    private final String api;
    private final String audience;
    private final String tokenUrl;
    private final String clientId;
    private final String clientSecret;
    private String token;
    private Instant tokenExpires = Instant.EPOCH;

    public Auth0GuestIdentity(@Value("${erp.auth0.issuer}") String issuer,
                              @Value("${erp.auth0.guest-svc-client-id}") String clientId,
                              @Value("${erp.auth0.guest-svc-client-secret}") String clientSecret) {
        // JDK HttpClient on HTTP/1.1: PATCH is needed (HttpURLConnection can't send it), h2c upgrades fail (D-372).
        JdkClientHttpRequestFactory f = new JdkClientHttpRequestFactory(HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(Duration.ofSeconds(3)).build());
        f.setReadTimeout(Duration.ofSeconds(15));
        this.http = RestClient.builder().requestFactory(f).build();
        this.api = issuer + "api/v2";
        this.audience = issuer + "api/v2/";
        this.tokenUrl = issuer + "oauth/token";
        this.clientId = clientId;
        this.clientSecret = clientSecret;
    }

    @Override
    public Optional<Account> findByPhone(String mobileE164) {
        return call(() -> {
            String q = "phone_number:\"" + mobileE164 + "\" AND identities.connection:\"" + CONNECTION + "\"";
            // q as a URI variable: variables are fully encoded, so the "+" of the number is sent as %2B (a bare "+"
            // in a query string means a space and the search would find nobody).
            var uri = UriComponentsBuilder.fromUriString(api + "/users").queryParam("q", "{q}").queryParam("search_engine", "v3")
                    .queryParam("fields", "user_id,phone_number,app_metadata").encode().buildAndExpand(q).toUri();
            List<Map<String, Object>> users = http.get().uri(uri).headers(h -> h.setBearerAuth(token())).retrieve().body(LIST);
            return users == null ? Optional.<Account>empty() : users.stream()
                    .filter(u -> mobileE164.equals(u.get("phone_number")))
                    .map(u -> new Account(String.valueOf(u.get("user_id")), guestId(u.get("app_metadata"))))
                    .findFirst();
        });
    }

    @Override
    public String create(Member m) {
        return call(() -> {
            Map<String, Object> body = new LinkedHashMap<>(profile(m));
            body.put("connection", CONNECTION);
            body.put("phone_number", m.mobileE164());
            body.put("phone_verified", false);   // verified by the member's first code
            body.put("email_verified", false);
            // Auth0 answers an existing number with the same account (seen in the spike), so a retry can't duplicate it.
            Map<String, Object> created = http.post().uri(api + "/users").headers(h -> h.setBearerAuth(token()))
                    .contentType(MediaType.APPLICATION_JSON).body(body).retrieve().body(MAP);
            return String.valueOf(created.get("user_id"));
        });
    }

    @Override
    public void update(String subject, Member m) {
        call(() -> http.patch().uri(api + "/users/{id}", subject).headers(h -> h.setBearerAuth(token()))
                .contentType(MediaType.APPLICATION_JSON).body(profile(m)).retrieve().toBodilessEntity());
    }

    /** Fields written on create and update. app_metadata is merged by Auth0, so other keys stay. */
    private static Map<String, Object> profile(Member m) {
        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("guest_id", m.guestId().toString());
        meta.put("member_email", m.email());     // the guest-login Action links Google by this (D-164)
        meta.put("membership_id", m.membershipId());
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("email", m.email());
        body.put("given_name", m.firstName());
        body.put("family_name", m.lastName());
        body.put("name", (m.firstName() + " " + m.lastName()).strip());
        body.put("app_metadata", meta);
        return body;
    }

    private static UUID guestId(Object appMetadata) {
        if (appMetadata instanceof Map<?, ?> meta && meta.get("guest_id") instanceof String s) {
            try {
                return UUID.fromString(s);
            } catch (IllegalArgumentException e) {
                return null;
            }
        }
        return null;
    }

    private synchronized String token() {
        if (Instant.now().isBefore(tokenExpires)) return token;
        var form = new LinkedMultiValueMap<String, String>();
        form.add("grant_type", "client_credentials");
        form.add("client_id", clientId);
        form.add("client_secret", clientSecret);
        form.add("audience", audience);
        Map<String, Object> t = http.post().uri(tokenUrl).contentType(MediaType.APPLICATION_FORM_URLENCODED).body(form)
                .retrieve().body(MAP);
        token = String.valueOf(t.get("access_token"));
        tokenExpires = Instant.now().plusSeconds(((Number) t.get("expires_in")).longValue() - 60);
        return token;
    }

    private <T> T call(Supplier<T> action) {
        try {
            return action.get();
        } catch (ResourceAccessException | HttpServerErrorException e) {
            throw new Unavailable("Identity system unavailable", e);
        } catch (HttpClientErrorException e) {
            if (e.getStatusCode().isSameCodeAs(HttpStatusCode.valueOf(401))) {
                synchronized (this) { tokenExpires = Instant.EPOCH; }   // stale token; the next call fetches a new one
            }
            if (e.getStatusCode().isSameCodeAs(HttpStatusCode.valueOf(401)) || e.getStatusCode().isSameCodeAs(HttpStatusCode.valueOf(403))
                    || e.getStatusCode().isSameCodeAs(HttpStatusCode.valueOf(429))) {
                throw new Unavailable("Identity system refused the service call (" + e.getStatusCode().value() + ")", e);
            }
            throw e;
        }
    }
}
