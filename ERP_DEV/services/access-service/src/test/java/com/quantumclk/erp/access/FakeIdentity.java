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
    /** User-level (direct) permissions on erp-api per user (2.2-R6b): the Auth0 copy of active temporary grants. */
    public final Map<String, Set<String>> direct = new ConcurrentHashMap<>();
    public final List<String> loggedOut = Collections.synchronizedList(new ArrayList<>());
    /**
     * Order of the account calls, e.g. "replaceJobRole:auth0|…", "setEnabled:auth0|…", "setScope:auth0|…",
     * "resetMfa:auth0|…", "logout:auth0|…", "addPermissions:auth0|…", "removePermissions:auth0|…". A refused call is not recorded.
     */
    public final List<String> calls = Collections.synchronizedList(new ArrayList<>());
    public volatile boolean down;
    /** Calls refused like a 403/429 from Auth0, by method name, e.g. "logout" (2.2-R6a-F1, Q-219). */
    public final Set<String> failOn = ConcurrentHashMap.newKeySet();
    /** The next replaceJobRole removes the old job roles, then fails before adding the new one (Auth0 makes two calls). Once only. */
    public volatile boolean replaceStopsHalfway;

    public void reset() {
        users.clear(); roles.clear(); names.clear(); scopes.clear(); direct.clear(); loggedOut.clear(); calls.clear();
        down = false; failOn.clear(); replaceStopsHalfway = false;
    }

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
    private void check(String call) {
        check();
        if (failOn.contains(call)) throw new Unavailable(call + " refused", null);
    }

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
        check("setEnabled");
        UserState u = users.get(userId);
        users.put(userId, new UserState(u.id(), u.email(), enabled, u.emailVerified(), u.loginsCount(), u.lastPasswordReset()));
        calls.add("setEnabled:" + userId);
    }
    @Override public void setScope(String userId, String property, List<String> departments) {
        check("setScope");
        List<String> v = new ArrayList<>(); v.add(property); v.addAll(departments);
        scopes.put(userId, v); calls.add("setScope:" + userId);
    }
    @Override public void logout(String userId) { check("logout"); loggedOut.add(userId); calls.add("logout:" + userId); }
    @Override public void resetMfa(String userId) { check("resetMfa"); calls.add("resetMfa:" + userId); }
    @Override public void replaceJobRole(String userId, String role, Collection<String> jobRoles) {
        check("replaceJobRole");
        if (replaceStopsHalfway) {
            replaceStopsHalfway = false;
            roles.computeIfAbsent(userId, k -> new ArrayList<>()).removeIf(jobRoles::contains);
            throw new Unavailable("replaceJobRole stopped after removing the old role", null);
        }
        roles.put(userId, new ArrayList<>(List.of(role)));
        calls.add("replaceJobRole:" + userId);
    }
    @Override public void addPermissions(String userId, Collection<String> permissions) {
        check("addPermissions");
        direct.computeIfAbsent(userId, k -> ConcurrentHashMap.newKeySet()).addAll(permissions);
        calls.add("addPermissions:" + userId);
    }
    @Override public void removePermissions(String userId, Collection<String> permissions) {
        check("removePermissions");
        direct.computeIfAbsent(userId, k -> ConcurrentHashMap.newKeySet()).removeAll(permissions);
        calls.add("removePermissions:" + userId);
    }
    @Override public Set<String> directPermissions(String userId) {
        check("directPermissions");
        return Set.copyOf(direct.getOrDefault(userId, Set.of()));
    }
}
