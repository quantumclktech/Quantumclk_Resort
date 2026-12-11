package com.quantumclk.erp.guest.security;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Audit labels name the calling app in words (2.0-I4b): Auth0 puts the app's client id in azp, which means nothing to
 * a reader of the audit. The ids come from the same settings that allow the apps in (.env); an unknown id stays as it is.
 */
@Component
public class AppNames {

    private final Map<String, String> names = new HashMap<>();

    AppNames(@Value("${erp.auth0.internal-clients}") List<String> internalClients,
             @Value("${erp.auth0.guest-clients}") List<String> guestClients) {
        internalClients.stream().map(String::trim).filter(c -> !c.isEmpty()).forEach(c -> names.put(c, "access-service"));
        guestClients.stream().map(String::trim).filter(c -> !c.isEmpty()).forEach(c -> names.put(c, "guest-web"));
    }

    /** "guest-web" for the website's client id; null and unknown ids are returned unchanged. */
    public String of(String clientId) {
        return clientId == null ? null : names.getOrDefault(clientId, clientId);
    }
}
