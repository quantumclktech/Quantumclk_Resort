package com.quantumclk.erp.guest.identity;

import com.github.tomakehurst.wiremock.WireMockServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static com.github.tomakehurst.wiremock.client.WireMock.*;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * The Auth0 Management API calls guest-service makes for members (2.0-I6a, D-378, D-380), against a WireMock stand-in
 * for the tenant (2.0 plan §3 "Tests"). The same calls were run on the real dev tenant with the app's own permissions
 * in the I6a spike (DEVLOG 2026-12-10).
 */
class Auth0GuestIdentityTest {

    static WireMockServer auth0;
    Auth0GuestIdentity identity;
    static final UUID GUEST = UUID.fromString("11111111-2222-3333-4444-555555555555");
    static final GuestIdentity.Member MEMBER =
            new GuestIdentity.Member("+919876543210", "rohan@example.test", "Rohan", "Sharma", GUEST, "GRH-LM-0101");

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
        identity = new Auth0GuestIdentity(auth0.baseUrl() + "/", "guest-svc", "s3cret");
    }

    @Test
    void createsAPasswordlessPhoneAccountWithOurIdsInAppMetadata() {
        auth0.stubFor(post("/api/v2/users").willReturn(okJson("{\"user_id\":\"sms|abc\"}")));

        assertThat(identity.create(MEMBER)).isEqualTo("sms|abc");

        auth0.verify(postRequestedFor(urlEqualTo("/oauth/token"))
                .withRequestBody(containing("grant_type=client_credentials"))
                .withRequestBody(containing("client_id=guest-svc")));
        auth0.verify(postRequestedFor(urlEqualTo("/api/v2/users"))
                .withHeader("Authorization", equalTo("Bearer mgmt-token"))
                .withRequestBody(matchingJsonPath("$.connection", equalTo("sms")))
                .withRequestBody(matchingJsonPath("$.phone_number", equalTo("+919876543210")))
                .withRequestBody(matchingJsonPath("$.phone_verified", equalTo("false")))
                .withRequestBody(matchingJsonPath("$.email", equalTo("rohan@example.test")))
                .withRequestBody(matchingJsonPath("$.email_verified", equalTo("false")))
                .withRequestBody(matchingJsonPath("$.app_metadata.guest_id", equalTo(GUEST.toString())))
                .withRequestBody(matchingJsonPath("$.app_metadata.member_email", equalTo("rohan@example.test")))
                .withRequestBody(matchingJsonPath("$.app_metadata.membership_id", equalTo("GRH-LM-0101"))));
        // No password is ever sent: members sign in with a WhatsApp code (D-342).
        assertThat(auth0.findAll(postRequestedFor(urlEqualTo("/api/v2/users"))).getFirst().getBodyAsString()).doesNotContain("password");
    }

    @Test
    void findsTheAccountByPhoneInTheSmsConnectionOnly() {
        auth0.stubFor(get(urlPathEqualTo("/api/v2/users"))
                .withQueryParam("q", equalTo("phone_number:\"+919876543210\" AND identities.connection:\"sms\""))
                .willReturn(okJson("""
                        [{"user_id":"sms|7","phone_number":"+919876543210","app_metadata":{"guest_id":"11111111-2222-3333-4444-555555555555"}}]""")));

        GuestIdentity.Account a = identity.findByPhone("+919876543210").orElseThrow();
        assertThat(a.subject()).isEqualTo("sms|7");
        assertThat(a.guestId()).isEqualTo(GUEST);
    }

    @Test
    void anAccountWithoutOurIdOrWithAnotherNumberIsHandled() {
        auth0.stubFor(get(urlPathEqualTo("/api/v2/users")).willReturn(okJson("""
                [{"user_id":"sms|8","phone_number":"+910000000000"},
                 {"user_id":"sms|9","phone_number":"+919876543210","app_metadata":{"guest_id":"not-a-uuid"}}]""")));

        GuestIdentity.Account a = identity.findByPhone("+919876543210").orElseThrow();
        assertThat(a.subject()).isEqualTo("sms|9");   // exact number only
        assertThat(a.guestId()).isNull();
    }

    @Test
    void noAccountIsEmpty() {
        auth0.stubFor(get(urlPathEqualTo("/api/v2/users")).willReturn(okJson("[]")));
        assertThat(identity.findByPhone("+919876543210")).isEmpty();
    }

    @Test
    void updatesAnExistingAccountWithPatch() {
        auth0.stubFor(patch(urlEqualTo("/api/v2/users/sms%7C7")).willReturn(okJson("{}")));

        identity.update("sms|7", MEMBER);

        auth0.verify(patchRequestedFor(urlEqualTo("/api/v2/users/sms%7C7"))
                .withRequestBody(matchingJsonPath("$.app_metadata.guest_id", equalTo(GUEST.toString())))
                .withRequestBody(matchingJsonPath("$.given_name", equalTo("Rohan"))));
    }

    @Test
    void theManagementTokenIsReused() {
        auth0.stubFor(get(urlPathEqualTo("/api/v2/users")).willReturn(okJson("[]")));
        identity.findByPhone("+919876543210");
        identity.findByPhone("+919876543211");
        auth0.verify(1, postRequestedFor(urlEqualTo("/oauth/token")));
    }

    @Test
    void auth0DownOrRefusingIsUnavailable() {
        auth0.stubFor(get(urlPathEqualTo("/api/v2/users")).willReturn(aResponse().withStatus(503)));
        assertThatThrownBy(() -> identity.findByPhone("+919876543210")).isInstanceOf(GuestIdentity.Unavailable.class);

        auth0.stubFor(post("/api/v2/users").willReturn(aResponse().withStatus(403)));
        assertThatThrownBy(() -> identity.create(MEMBER)).isInstanceOf(GuestIdentity.Unavailable.class);

        auth0.stubFor(post("/api/v2/users").willReturn(aResponse().withStatus(429)));
        assertThatThrownBy(() -> identity.create(MEMBER)).isInstanceOf(GuestIdentity.Unavailable.class);
    }

    @Test
    void aRejectedTokenIsFetchedAgainOnTheNextCall() {
        auth0.stubFor(get(urlPathEqualTo("/api/v2/users")).willReturn(aResponse().withStatus(401)));
        assertThatThrownBy(() -> identity.findByPhone("+919876543210")).isInstanceOf(GuestIdentity.Unavailable.class);

        auth0.stubFor(get(urlPathEqualTo("/api/v2/users")).willReturn(okJson("[]")));
        identity.findByPhone("+919876543210");
        auth0.verify(2, postRequestedFor(urlEqualTo("/oauth/token")));
    }
}
