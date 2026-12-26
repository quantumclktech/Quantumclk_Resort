package com.quantumclk.erp.access.identity;

import com.github.tomakehurst.wiremock.WireMockServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static com.github.tomakehurst.wiremock.client.WireMock.*;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * The Auth0 Management API calls access-service makes (2.0-I4), against a WireMock stand-in for the tenant. The same
 * calls were run against the real dev tenant with the app's minimal permissions in the I4 spike (DEVLOG 2026-12-02).
 */
class Auth0AdminTest {

    static WireMockServer auth0;
    Auth0Admin admin;

    @BeforeAll
    static void start() {
        auth0 = new WireMockServer(wireMockConfig().dynamicPort());
        auth0.start();
    }

    @AfterAll
    static void stop() {
        auth0.stop();
    }

    @BeforeEach
    void setUp() {
        auth0.resetAll();
        auth0.stubFor(post("/oauth/token").willReturn(okJson("{\"access_token\":\"mgmt-token\",\"expires_in\":86400}")));
        admin = new Auth0Admin(auth0.baseUrl() + "/", "access-svc", "s3cret", "http://localhost:8088/erp/");
    }

    @Test
    void createsTheStaffAccountWithoutAuth0SendingAnything() {
        auth0.stubFor(post("/api/v2/users").willReturn(okJson("{\"user_id\":\"auth0|abc\"}")));

        assertThat(admin.createUser(new IdentityAdmin.NewUser("ravi@example.test", "Ravi", "Kumar"))).isEqualTo("auth0|abc");

        auth0.verify(postRequestedFor(urlEqualTo("/oauth/token"))
                .withRequestBody(matchingJsonPath("$.grant_type", equalTo("client_credentials")))
                .withRequestBody(matchingJsonPath("$.audience", equalTo(auth0.baseUrl() + "/api/v2/"))));
        auth0.verify(postRequestedFor(urlEqualTo("/api/v2/users"))
                .withHeader("Authorization", equalTo("Bearer mgmt-token"))
                .withRequestBody(matchingJsonPath("$.connection", equalTo("staff-db")))
                .withRequestBody(matchingJsonPath("$.email", equalTo("ravi@example.test")))
                .withRequestBody(matchingJsonPath("$.email_verified", equalTo("false")))
                .withRequestBody(matchingJsonPath("$.verify_email", equalTo("false")))
                .withRequestBody(matchingJsonPath("$.app_metadata.erp_status", equalTo("INVITED")))
                .withRequestBody(matchingJsonPath("$.password")));
    }

    @Test
    void anExistingEmailIsAConflict() {
        auth0.stubFor(post("/api/v2/users").willReturn(aResponse().withStatus(409).withBody("{\"message\":\"The user already exists.\"}")));
        assertThatThrownBy(() -> admin.createUser(new IdentityAdmin.NewUser("x@example.test", "X", "Y")))
                .isInstanceOf(IdentityAdmin.Conflict.class);
    }

    @Test
    void findsOnlyDatabaseAccountsByEmail() {
        auth0.stubFor(get(urlPathEqualTo("/api/v2/users-by-email")).withQueryParam("email", equalTo("a@example.test"))
                .willReturn(okJson("""
                        [{"user_id":"google-oauth2|1","email":"a@example.test"},
                         {"user_id":"auth0|7","email":"a@example.test","email_verified":true,"logins_count":3}]""")));
        IdentityAdmin.UserState u = admin.findByEmail("a@example.test").orElseThrow();
        assertThat(u.id()).isEqualTo("auth0|7");
        assertThat(u.loginsCount()).isEqualTo(3);
        assertThat(u.enabled()).isTrue();
        assertThat(u.lastPasswordReset()).isNull();
    }

    @Test
    void readsWhenTheInviteLinkWasUsed() {   // D-393: the used ticket sets last_password_reset, logins stay 0
        auth0.stubFor(get(urlPathMatching("/api/v2/users/.+")).willReturn(okJson("""
                {"user_id":"auth0|9","email":"b@example.test","email_verified":true,"logins_count":0,
                 "last_password_reset":"2026-12-11T06:30:12.345Z"}""")));
        IdentityAdmin.UserState u = admin.getUser("auth0|9").orElseThrow();
        assertThat(u.loginsCount()).isZero();
        assertThat(u.lastPasswordReset()).isEqualTo(java.time.Instant.parse("2026-12-11T06:30:12.345Z"));
    }

    @Test
    void assignsARoleByItsIdLookedUpOnce() {
        auth0.stubFor(get(urlPathEqualTo("/api/v2/roles")).withQueryParam("name_filter", equalTo("SALES_EXECUTIVE"))
                .willReturn(okJson("[{\"id\":\"rol_SE\",\"name\":\"SALES_EXECUTIVE\"}]")));
        auth0.stubFor(post(urlPathMatching("/api/v2/users/.+/roles")).willReturn(aResponse().withStatus(204)));

        admin.assignRole("auth0|abc", "SALES_EXECUTIVE");
        admin.assignRole("auth0|def", "SALES_EXECUTIVE");

        auth0.verify(1, getRequestedFor(urlPathEqualTo("/api/v2/roles")));
        auth0.verify(2, postRequestedFor(urlPathMatching("/api/v2/users/.+/roles"))
                .withRequestBody(equalToJson("{\"roles\":[\"rol_SE\"]}")));
    }

    @Test
    void theSetupLinkIsASingleUse72HourTicketBackToTheErpSignIn() {
        auth0.stubFor(post("/api/v2/tickets/password-change").willReturn(okJson("{\"ticket\":\"https://tenant/lo/reset?ticket=T1\"}")));

        assertThat(admin.setupLink("auth0|abc", "ravi@example.test")).isEqualTo("https://tenant/lo/reset?ticket=T1");

        auth0.verify(postRequestedFor(urlEqualTo("/api/v2/tickets/password-change"))
                .withRequestBody(matchingJsonPath("$.user_id", equalTo("auth0|abc")))
                .withRequestBody(matchingJsonPath("$.ttl_sec", equalTo("259200")))
                .withRequestBody(matchingJsonPath("$.mark_email_as_verified", equalTo("true")))
                .withRequestBody(matchingJsonPath("$.result_url", equalTo("http://localhost:8088/erp/?login_hint=ravi@example.test"))));
    }

    @Test
    void resetOtpDeletesAllAuthenticationMethods() {   // D-392/D-394
        auth0.stubFor(delete(urlPathMatching("/api/v2/users/.+/authentication-methods")).willReturn(aResponse().withStatus(204)));
        admin.resetMfa("auth0|abc");
        auth0.verify(deleteRequestedFor(urlPathMatching("/api/v2/users/auth0(%7C|.)abc/authentication-methods")));
    }

    @Test
    void anEditedNameIsCopiedToTheAuth0User() {   // D-391
        auth0.stubFor(patch(urlPathMatching("/api/v2/users/.+")).willReturn(okJson("{}")));
        admin.updateName("auth0|abc", "Samir", "Rao");
        auth0.verify(patchRequestedFor(urlPathMatching("/api/v2/users/.+"))
                .withRequestBody(equalToJson("{\"given_name\":\"Samir\",\"family_name\":\"Rao\",\"name\":\"Samir Rao\"}")));
    }

    @Test
    void deactivationBlocksMarksDisabledAndEndsSessions() {
        auth0.stubFor(patch(urlPathMatching("/api/v2/users/.+")).willReturn(okJson("{}")));
        auth0.stubFor(delete(urlPathMatching("/api/v2/users/.+/(sessions|refresh-tokens)")).willReturn(aResponse().withStatus(202)));

        admin.setEnabled("auth0|abc", false);
        admin.logout("auth0|abc");

        auth0.verify(patchRequestedFor(urlPathMatching("/api/v2/users/.+"))
                .withRequestBody(matchingJsonPath("$.blocked", equalTo("true")))
                .withRequestBody(matchingJsonPath("$.app_metadata.erp_status", equalTo("DISABLED"))));
        auth0.verify(deleteRequestedFor(urlPathMatching("/api/v2/users/.+/sessions")));
        auth0.verify(deleteRequestedFor(urlPathMatching("/api/v2/users/.+/refresh-tokens")));
    }

    @Test
    void scopeIsCopiedToAppMetadataOnlyAsCodes() {   // 2.2-R3 plan §3.2, D-422
        auth0.stubFor(patch(urlPathMatching("/api/v2/users/auth0(%7C|\\|)abc")).willReturn(okJson("{}")));

        admin.setScope("auth0|abc", "GHR", List.of("SALES", "MEMBERSHIP"));

        auth0.verify(1, patchRequestedFor(urlPathMatching("/api/v2/users/auth0(%7C|\\|)abc"))
                .withHeader("Authorization", equalTo("Bearer mgmt-token"))
                .withRequestBody(equalToJson("""
                        {"app_metadata":{"erp_scope":{"property":"GHR","departments":["SALES","MEMBERSHIP"]}}}""")));
    }

    @Test
    void aScopePushDuringAnOutageIsUnavailable() {
        auth0.stubFor(patch(urlPathMatching("/api/v2/users/.+")).willReturn(aResponse().withStatus(503)));
        assertThatThrownBy(() -> admin.setScope("auth0|abc", "GHR", List.of("SALES"))).isInstanceOf(IdentityAdmin.Unavailable.class);
    }

    @Test
    void roleChangeRemovesOtherJobRolesThenAddsTheNewOne() {
        auth0.stubFor(get(urlPathMatching("/api/v2/users/.+/roles")).willReturn(okJson("""
                [{"id":"rol_M","name":"MANAGER"},{"id":"rol_X","name":"SOMETHING_ELSE"}]""")));
        auth0.stubFor(delete(urlPathMatching("/api/v2/users/.+/roles")).willReturn(aResponse().withStatus(204)));
        auth0.stubFor(get(urlPathEqualTo("/api/v2/roles")).willReturn(okJson("[{\"id\":\"rol_SE\",\"name\":\"SALES_EXECUTIVE\"}]")));
        auth0.stubFor(post(urlPathMatching("/api/v2/users/.+/roles")).willReturn(aResponse().withStatus(204)));

        admin.replaceJobRole("auth0|abc", "SALES_EXECUTIVE", List.of("ADMIN", "MANAGER", "SALES_EXECUTIVE"));

        auth0.verify(deleteRequestedFor(urlPathMatching("/api/v2/users/.+/roles")).withRequestBody(equalToJson("{\"roles\":[\"rol_M\"]}")));
        auth0.verify(postRequestedFor(urlPathMatching("/api/v2/users/.+/roles")).withRequestBody(equalToJson("{\"roles\":[\"rol_SE\"]}")));
    }

    @Test
    void outagesAndRefusedTokensAreUnavailableAndTheTokenIsFetchedAgain() {
        auth0.stubFor(get(urlPathMatching("/api/v2/users/.+")).willReturn(aResponse().withStatus(503)));
        assertThatThrownBy(() -> admin.getUser("auth0|abc")).isInstanceOf(IdentityAdmin.Unavailable.class);

        auth0.stubFor(get(urlPathMatching("/api/v2/users/.+")).willReturn(aResponse().withStatus(401)));
        assertThatThrownBy(() -> admin.getUser("auth0|abc")).isInstanceOf(IdentityAdmin.Unavailable.class);
        auth0.stubFor(get(urlPathMatching("/api/v2/users/.+")).willReturn(okJson("{\"user_id\":\"auth0|abc\",\"blocked\":true}")));
        assertThat(admin.getUser("auth0|abc").orElseThrow().enabled()).isFalse();
        auth0.verify(2, postRequestedFor(urlEqualTo("/oauth/token")));   // a new token after the 401
    }

    @Test
    void aMissingGrantIsUnavailableNotAServerError() {
        // Q-210 / D-405: a 403 (the service's Auth0 app lacks a scope) must not surface as a 500.
        auth0.stubFor(get(urlPathMatching("/api/v2/users/.+")).willReturn(aResponse().withStatus(403)
                .withBody("{\"statusCode\":403,\"error\":\"Forbidden\",\"message\":\"Insufficient scope\"}")));
        assertThatThrownBy(() -> admin.getUser("auth0|abc")).isInstanceOf(IdentityAdmin.Unavailable.class);
    }

    // ---- 2.2-R6b (D-455): user-level permissions, the Auth0 copy of temporary grants. Same calls as the slice 1 spike
    // on the dev tenant (DEVLOG 2026-12-25): POST 201, DELETE 204, with the app's existing read:users / update:users.

    @Test
    void addsADirectPermissionOnTheErpApi() {
        auth0.stubFor(post(urlPathMatching("/api/v2/users/.+/permissions")).willReturn(aResponse().withStatus(201)));
        admin.addPermissions("auth0|abc", List.of("memberships.read_all"));
        auth0.verify(postRequestedFor(urlPathMatching("/api/v2/users/auth0(%7C|.)abc/permissions"))
                .withHeader("Authorization", equalTo("Bearer mgmt-token"))
                .withRequestBody(equalToJson("""
                        {"permissions":[{"resource_server_identifier":"erp-api","permission_name":"memberships.read_all"}]}""")));
    }

    @Test
    void removesADirectPermissionWithTheSameBody() {
        auth0.stubFor(delete(urlPathMatching("/api/v2/users/.+/permissions")).willReturn(aResponse().withStatus(204)));
        admin.removePermissions("auth0|abc", List.of("memberships.read_all", "audit.read"));
        auth0.verify(deleteRequestedFor(urlPathMatching("/api/v2/users/auth0(%7C|.)abc/permissions"))
                .withRequestBody(equalToJson("""
                        {"permissions":[{"resource_server_identifier":"erp-api","permission_name":"memberships.read_all"},
                                        {"resource_server_identifier":"erp-api","permission_name":"audit.read"}]}""")));
    }

    @Test
    void directPermissionsAreOnlyTheErpApiOnesWithADirectSource() {
        auth0.stubFor(get(urlPathMatching("/api/v2/users/.+/permissions")).willReturn(okJson("""
                [{"permission_name":"memberships.register","resource_server_identifier":"erp-api","sources":[{"source_type":"ROLE"}]},
                 {"permission_name":"memberships.read_all","resource_server_identifier":"erp-api","sources":[{"source_type":"DIRECT"}]},
                 {"permission_name":"audit.read","resource_server_identifier":"erp-api","sources":[{"source_type":"ROLE"},{"source_type":"DIRECT"}]},
                 {"permission_name":"guest.read","resource_server_identifier":"guest-api","sources":[{"source_type":"DIRECT"}]}]""")));
        assertThat(admin.directPermissions("auth0|abc")).containsExactlyInAnyOrder("memberships.read_all", "audit.read");
        auth0.verify(getRequestedFor(urlPathMatching("/api/v2/users/.+/permissions")).withQueryParam("per_page", equalTo("100")));
    }

    @Test
    void aRefusedPermissionCallIsUnavailable() {   // e.g. a missing grant or a plan limit (Q-217): 502 for the caller
        auth0.stubFor(post(urlPathMatching("/api/v2/users/.+/permissions")).willReturn(aResponse().withStatus(403)));
        assertThatThrownBy(() -> admin.addPermissions("auth0|abc", List.of("audit.read"))).isInstanceOf(IdentityAdmin.Unavailable.class);
    }
}
