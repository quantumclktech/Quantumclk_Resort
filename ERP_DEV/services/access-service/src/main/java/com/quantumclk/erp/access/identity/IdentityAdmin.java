package com.quantumclk.erp.access.identity;

import java.util.Collection;
import java.util.Optional;

/**
 * The only identity-provider calls the ERP makes for employee accounts (Auth0 Management API since 2.0-I4; ADR-006).
 * Every method is safe to repeat, so a failed provisioning can simply be retried (AUTHENTICATION §10).
 * User ids are the provider's subject, e.g. {@code auth0|65f…} (the token's {@code sub}).
 */
public interface IdentityAdmin {

    record NewUser(String email, String firstName, String lastName) { }

    /** loginsCount > 0 = the employee has signed in at least once (with their OTP). */
    record UserState(String id, String email, boolean enabled, boolean emailVerified, int loginsCount, java.time.Instant lastPasswordReset) { }

    /** Creates the staff account with an unknown random password. @throws Conflict if the email exists. */
    String createUser(NewUser user);

    Optional<UserState> findByEmail(String email);

    Optional<UserState> getUser(String id);

    /** Gives the user one job role (allow-listed by the caller). Already assigned is fine. */
    void assignRole(String userId, String role);

    /** A one-time "set your password" link (72 h) that returns to the ERP sign-in page. Sending it is the caller's job. */
    String setupLink(String userId, String email);

    /** Removes every MFA enrolment (OTP app etc.); the user enrols again at the next sign-in (D-392). */
    void resetMfa(String userId);

    /** Copies an edited name to the identity provider (D-391); email and username never change. */
    void updateName(String userId, String firstName, String lastName);

    /** enabled=false blocks sign-in and token refresh at once (plus erp_status for the post-login Action). */
    void setEnabled(String userId, boolean enabled);

    /**
     * Copies where the employee works to {@code app_metadata.erp_scope = {property, departments}} (2.2-R3, D-422); the
     * staff-login Action puts it in the token. Replaces the whole erp_scope object; access_db stays the source.
     */
    void setScope(String userId, String property, java.util.List<String> departments);

    /** Ends all of the user's sessions and revokes their refresh tokens. */
    void logout(String userId);

    /** Leaves exactly one of the given job roles: removes the others, adds {@code role}. */
    void replaceJobRole(String userId, String role, Collection<String> jobRoles);

    /**
     * Adds user-level (direct) permissions on the ERP API, the Auth0 copy of active temporary grants (2.2-R6b, D-455).
     * With RBAC on, Auth0 puts them in the token's {@code permissions} claim next to the role's. Already held is fine.
     */
    void addPermissions(String userId, Collection<String> permissions);

    /** Removes user-level permissions on the ERP API; ones the user doesn't hold directly are ignored. Role permissions stay. */
    void removePermissions(String userId, Collection<String> permissions);

    /** The user's user-level (direct) permissions on the ERP API, without those that come only from a role. */
    java.util.Set<String> directPermissions(String userId);

    /** The provider can't be reached or answered 5xx/401: nothing to blame on the request; retry later. */
    class Unavailable extends RuntimeException {
        public Unavailable(String message, Throwable cause) { super(message, cause); }
    }

    /** Email already taken in the identity provider. */
    class Conflict extends RuntimeException {
        public Conflict(String message) { super(message); }
    }

    /** The account exists but the invite email could not be sent (usually SMTP). */
    class EmailFailed extends RuntimeException {
        public EmailFailed(String message, Throwable cause) { super(message, cause); }
    }
}
