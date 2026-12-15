package com.quantumclk.erp.guest.guest;

import com.quantumclk.erp.guest.guest.GuestService.Provision;
import com.quantumclk.erp.guest.guest.GuestService.Result;
import com.quantumclk.erp.guest.security.AppNames;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;
import java.util.UUID;

/**
 * {@code /internal/guests/**}: called by access-service only (its Auth0 machine token with {@code guests.provision});
 * {@code /api/v1/portal/me}: the signed-in guest's own profile (website token, aud guest-api). See api.md "guest-service".
 */
@RestController
public class GuestController {

    public record ProvisionRequest(
            @NotBlank @Email @Size(max = 254) String email,
            @NotBlank @Size(max = 100) String firstName,
            @NotBlank @Size(max = 100) String lastName,
            // Members sign in with a WhatsApp code to this number (D-342), so it is required (2.0-I6a).
            @NotBlank @Size(max = 20) String mobile,
            @NotBlank @Pattern(regexp = "^GRH-LM-[0-9]{4}$", message = "GRH-LM-0000") String membershipId,
            @Size(max = 40) String validUntil,
            @Size(max = 50) String requestedBy) { }

    public record ResendRequest(@Size(max = 40) String validUntil, @Size(max = 50) String requestedBy) { }

    private final GuestService guests;

    private final AppNames apps;

    GuestController(GuestService guests, AppNames apps) {
        this.guests = guests;
        this.apps = apps;
    }

    @PostMapping("/internal/guests/provision")
    @PreAuthorize("hasAuthority('PERM_guests.provision')")
    Result provision(@Valid @RequestBody ProvisionRequest r, JwtAuthenticationToken auth) {
        return guests.provision(new Provision(r.email(), r.firstName(), r.lastName(), r.mobile(), r.membershipId(),
                r.validUntil(), r.requestedBy()), caller(auth));
    }

    @PostMapping("/internal/guests/{guestId}/resend")
    @PreAuthorize("hasAuthority('PERM_guests.provision')")
    Result resend(@PathVariable UUID guestId, @Valid @RequestBody(required = false) ResendRequest r, JwtAuthenticationToken auth) {
        return guests.resend(guestId, r == null ? null : r.validUntil(), caller(auth), r == null ? null : r.requestedBy());
    }

    /** Profile claims put into the website's access token by the Auth0 guest-login Action (2.0-I6a). */
    static final String NS = "https://goldenhills/";

    /** No id in the path: a guest can only ever read their own profile. */
    @PreAuthorize("isAuthenticated()")   // own data of the signed-in caller; any valid token of this chain (D-421)
    @GetMapping("/api/v1/portal/me")
    Map<String, Object> me(JwtAuthenticationToken auth) {
        var t = auth.getToken();
        return guests.me(new GuestService.Caller(t.getSubject(), uuid(t.getClaimAsString(NS + "guest_id")), t.getClaimAsString(NS + "sid"),
                apps.of(t.getClaimAsString("azp")), t.getClaimAsString(NS + "email"), t.getClaimAsBoolean(NS + "email_verified"),
                t.getClaimAsString(NS + "phone"), t.getClaimAsString(NS + "given_name"), t.getClaimAsString(NS + "family_name")));
    }

    private static UUID uuid(String s) {
        try {
            return s == null ? null : UUID.fromString(s);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    /** The calling app by name for the audit (access-service, guest-web); the token subject if there is no azp. */
    private String caller(JwtAuthenticationToken auth) {
        String azp = apps.of(auth.getToken().getClaimAsString("azp"));
        return azp != null ? azp : auth.getToken().getSubject();
    }
}
