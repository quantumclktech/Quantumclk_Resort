package com.quantumclk.erp.access;

import com.quantumclk.erp.access.identity.IdentityAdmin;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/** In-memory identity provider (stands in for Auth0) with switches for the failure cases of AUTHENTICATION §10. */
public class FakeIdentity implements IdentityAdmin {
    public final Map<String, UserState> users = new ConcurrentHashMap<>();
    public final Map<String, List<String>> roles = new ConcurrentHashMap<>();
    public final Map<String, String> names = new ConcurrentHashMap<>();
    /** app_metadata.erp_scope per user: property then department codes, as pushed (2.2-R3). */
    public final Map<String, List<String>> scopes = new ConcurrentHashMap<>();
    public final List<String> loggedOut = Collections.synchronizedList(new ArrayList<>());
    /** Order of the reset/logout calls, e.g. "resetMfa:auth0|…", "logout:auth0|…". */
    public final List<String> calls = Collections.synchronizedList(new ArrayList<>());
    public volatile boolean down;

    public void reset() { users.clear(); roles.clear(); names.clear(); scopes.clear(); loggedOut.clear(); calls.clear(); down = false; }

    /** The employee signs in for the first time (Auth0 would count the login). */
    public void signIn(String id) {
        UserState u = users.get(id);
        users.put(id, new UserState(u.id(), u.email(), u.enabled(), true, u.loginsCount() + 1, u.lastPasswordReset()));
    }

    /** The employee opens the invite link and sets a password (Auth0 sets last_password_reset, logins stay 0). */
    public void setPassword(String id) {
        UserState u = users.get(id);
        users.put(id, new UserState(u.id(), u.email(), u.enabled(), true, u.loginsCount(), java.time.Instant.now()));
    }

    private void check() { if (down) throw new Unavailable("down", null); }

    @Override public String createUser(NewUser u) {
        check();
        if (users.values().stream().anyMatch(x -> x.email().equals(u.email()))) throw new Conflict("exists");
        String id = "auth0|" + UUID.randomUUID().toString().replace("-", "").substring(0, 24);
        users.put(id, new UserState(id, u.email(), true, false, 0, null));
        return id;
    }
    @Override public Optional<UserState> findByEmail(String email) {
        check();
        return users.values().stream().filter(x -> x.email().equals(email)).findFirst();
    }
    @Override public Optional<UserState> getUser(String id) { check(); return Optional.ofNullable(users.get(id)); }
    @Override public void assignRole(String userId, String role) {
        check();
        roles.computeIfAbsent(userId, k -> new ArrayList<>()).add(role);
    }
    @Override public String setupLink(String userId, String email) { check(); return "https://tenant.example/lo/reset?ticket=" + userId; }
    @Override public void updateName(String userId, String firstName, String lastName) {
        check();
        names.put(userId, firstName + " " + lastName);
    }
    @Override public void setEnabled(String userId, boolean enabled) {
        check();
        UserState u = users.get(userId);
        users.put(userId, new UserState(u.id(), u.email(), enabled, u.emailVerified(), u.loginsCount(), u.lastPasswordReset()));
    }
    @Override public void setScope(String userId, String property, List<String> departments) {
        check();
        List<String> v = new ArrayList<>(); v.add(property); v.addAll(departments);
        scopes.put(userId, v); calls.add("setScope:" + userId);
    }
    @Override public void logout(String userId) { check(); loggedOut.add(userId); calls.add("logout:" + userId); }
    @Override public void resetMfa(String userId) { check(); calls.add("resetMfa:" + userId); }
    @Override public void replaceJobRole(String userId, String role, Collection<String> jobRoles) {
        check();
        roles.put(userId, new ArrayList<>(List.of(role)));
    }
}
