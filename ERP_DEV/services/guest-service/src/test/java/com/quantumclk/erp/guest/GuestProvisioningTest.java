package com.quantumclk.erp.guest;

import com.quantumclk.erp.guest.TestSupport.Guest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.json.JsonMapper;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Member accounts for verified Loyalty Memberships on Auth0 (REQ-MEM-008; 2.0-I6a, D-378…D-385): provision in the
 * WhatsApp-code connection by mobile, welcome email (D-379), resend, own profile, sign-in record, and the token rules.
 */
@SpringBootTest(properties = {
        "erp.landing.public-url=https://landing.example.test"})
@AutoConfigureMockMvc
@Import(TestSupport.class)
class GuestProvisioningTest {

    static final FakeGuestIdentity auth0 = TestSupport.AUTH0;
    static final RecordingMail mail = TestSupport.MAIL;
    static final String PROVISIONER = TestSupport.staff(List.of("guests.provision"));

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired JsonMapper json;

    @BeforeEach
    void reset() {
        auth0.reset();
        mail.broken = false;
    }

    static String email() {
        return "Rohan." + UUID.randomUUID().toString().substring(0, 8) + "@Example.test";
    }

    /** A fresh Indian mobile per test, in E.164 (rows are shared between tests). */
    static String mobile() {
        return "+9198" + (10_000_000 + ThreadLocalRandom.current().nextInt(89_999_999));
    }

    static Map<String, Object> member(String email, String mobile) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("email", email);
        m.put("firstName", "Rohan");
        m.put("lastName", "Sharma");
        m.put("mobile", mobile.substring(0, 3) + " " + mobile.substring(3, 8) + " " + mobile.substring(8));   // as typed by staff
        m.put("membershipId", "GRH-LM-0101");
        m.put("validUntil", "16 Nov 2027");
        m.put("requestedBy", "mohan.mgr");
        return m;
    }

    ResultActions provision(String token, Object body) throws Exception {
        var req = post("/internal/guests/provision").contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body));
        if (token != null) req.header("Authorization", "Bearer " + token);
        return mvc.perform(req);
    }

    UUID provisioned(String email, String mobile) throws Exception {
        String body = provision(PROVISIONER, member(email, mobile)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return UUID.fromString(json.readTree(body).get("guestUserId").asString());
    }

    ResultActions me(Guest g) throws Exception {
        return mvc.perform(get("/api/v1/portal/me").header("Authorization", "Bearer " + TestSupport.guest(g)));
    }

    // --- Provisioning ------------------------------------------------------------------------------------------------

    @Test
    void newMemberGetsAPhoneAccountAndTheWelcomeEmail() throws Exception {
        String email = email(), mobile = mobile();
        UUID id = provisioned(email, mobile);

        FakeGuestIdentity.Stored stored = auth0.byPhone.get(mobile);
        assertThat(stored.member().guestId()).isEqualTo(id);                       // our id on the Auth0 user (D-378)
        assertThat(stored.member().email()).isEqualTo(email.toLowerCase());        // kept for Google linking (D-164)
        assertThat(stored.member().membershipId()).isEqualTo("GRH-LM-0101");

        Map<String, Object> row = jdbc.queryForMap("SELECT * FROM guest_account WHERE guest_id = ?", id);
        assertThat(row.get("idp_subject")).isEqualTo(stored.subject());
        assertThat(row.get("source")).isEqualTo("MEMBERSHIP");
        assertThat(row.get("mobile_e164")).isEqualTo(mobile);
        assertThat(row.get("membership_id")).isEqualTo("GRH-LM-0101");             // D-383
        assertThat(row.get("welcome_count")).isEqualTo(1);

        List<SimpleMailMessage> sent = mail.to(email.toLowerCase());
        assertThat(sent).hasSize(1);
        String text = sent.getFirst().getText();
        assertThat(text).contains("Member ID: GRH-LM-0101", "Valid until: 16 Nov 2027",
                "https://landing.example.test/membership?login_hint=%2B" + mobile.substring(1));
        assertThat(text).doesNotContainIgnoringCase("password");                   // no password, no code (2.7a §4)

        assertThat(jdbc.queryForList("SELECT action FROM audit_event WHERE entity_id = ? ORDER BY occurred_at", String.class, id))
                .containsExactly("GUEST_PROVISIONED", "GUEST_WELCOME_SENT");
        assertThat(jdbc.queryForObject("SELECT actor_label FROM audit_event WHERE entity_id = ? LIMIT 1", String.class, id))
                .isEqualTo("access-service/mohan.mgr");   // the app by name, not its Auth0 client id (2.0-I4b)
    }

    @Test
    void provisioningTwiceReusesTheSameAccountAndId() throws Exception {
        String email = email(), mobile = mobile();
        UUID first = provisioned(email, mobile);
        UUID second = provisioned(email, mobile);
        assertThat(second).isEqualTo(first);
        assertThat(auth0.byPhone).hasSize(1);
        assertThat(mail.to(email.toLowerCase())).hasSize(2);
    }

    @Test
    void aWebsiteGuestWhoSignedUpWithWhatsAppBecomesTheMember() throws Exception {
        String mobile = mobile();
        String subject = auth0.signedUp(mobile);
        me(Guest.member(subject, null, mobile, null, "sid-1")).andExpect(status().isOk());   // row without email (D-384)
        UUID websiteRow = jdbc.queryForObject("SELECT guest_id FROM guest_account WHERE idp_subject = ?", UUID.class, subject);
        assertThat(jdbc.queryForObject("SELECT email FROM guest_account WHERE guest_id = ?", String.class, websiteRow)).isNull();

        UUID id = provisioned(email(), mobile);
        assertThat(id).isEqualTo(websiteRow);                                     // same person, same id
        assertThat(auth0.byPhone.get(mobile).subject()).isEqualTo(subject);       // updated, not created again
        // source = how the account began (unchanged, as before I6a); membership shows in membership_id (D-383).
        Map<String, Object> row = jdbc.queryForMap("SELECT source, membership_id, email FROM guest_account WHERE guest_id = ?", id);
        assertThat(row.get("source")).isEqualTo("SELF_REGISTERED");
        assertThat(row.get("membership_id")).isEqualTo("GRH-LM-0101");
        assertThat(row.get("email")).isNotNull();
    }

    @Test
    void anEmailAlreadyOnAnotherGuestDoesNotStopTheMember() throws Exception {
        // D-385: the member is created without the email on its row; the other row is left for staff to merge (Q-208).
        String email = email().toLowerCase();
        String mobile = mobile();
        String otherSubject = auth0.signedUp(mobile);
        me(Guest.member(otherSubject, null, mobile, null, "sid-1")).andExpect(status().isOk());   // the member's own phone row
        me(Guest.google(email, "sid-2")).andExpect(status().isOk());                               // another row holds the email

        UUID phoneRow = jdbc.queryForObject("SELECT guest_id FROM guest_account WHERE idp_subject = ?", UUID.class, otherSubject);
        UUID id = provisioned(email, mobile);
        assertThat(id).isEqualTo(phoneRow);
        assertThat(jdbc.queryForObject("SELECT membership_id FROM guest_account WHERE guest_id = ?", String.class, id)).isEqualTo("GRH-LM-0101");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM guest_account WHERE email = ?", Integer.class, email)).isEqualTo(1);
    }

    @Test
    void aFailedEmailStillReturnsTheAccountSoItCanBeResent() throws Exception {
        mail.broken = true;
        String email = email();
        String body = provision(PROVISIONER, member(email, mobile())).andExpect(status().isOk())
                .andExpect(jsonPath("$.welcomeSent").value(false)).andReturn().getResponse().getContentAsString();
        String id = json.readTree(body).get("guestUserId").asString();
        assertThat(jdbc.queryForList("SELECT action FROM audit_event WHERE entity_id = ?", String.class, UUID.fromString(id)))
                .contains("GUEST_WELCOME_FAILED");

        mail.broken = false;
        mvc.perform(post("/internal/guests/" + id + "/resend").header("Authorization", "Bearer " + PROVISIONER)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"validUntil\":\"16 Nov 2027\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.welcomeSent").value(true));
        assertThat(mail.to(email.toLowerCase())).hasSize(1);
    }

    @Test
    void resendForAGuestWhoIsNotAMemberSendsNothing() throws Exception {
        String mobile = mobile();
        String subject = auth0.signedUp(mobile);
        me(Guest.member(subject, null, mobile, null, "sid-1")).andExpect(status().isOk());
        UUID id = jdbc.queryForObject("SELECT guest_id FROM guest_account WHERE idp_subject = ?", UUID.class, subject);
        mvc.perform(post("/internal/guests/" + id + "/resend").header("Authorization", "Bearer " + PROVISIONER))
                .andExpect(status().isOk()).andExpect(jsonPath("$.welcomeSent").value(false));
    }

    @Test
    void auth0DownIs503AndNothingIsStored() throws Exception {
        auth0.down = true;
        String email = email();
        provision(PROVISIONER, member(email, mobile())).andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("IDENTITY_UNAVAILABLE"));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM guest_account WHERE email = ?", Integer.class, email.toLowerCase())).isZero();
        assertThat(mail.to(email.toLowerCase())).isEmpty();
    }

    @Test
    void resendForAnUnknownAccountIs404() throws Exception {
        mvc.perform(post("/internal/guests/" + UUID.randomUUID() + "/resend").header("Authorization", "Bearer " + PROVISIONER))
                .andExpect(status().isNotFound());
    }

    @Test
    void invalidRequestIs400WithFields() throws Exception {
        Map<String, Object> bad = member("not-an-email", mobile());
        bad.put("membershipId", "GHR-GOLD-1");
        bad.put("mobile", "");
        provision(PROVISIONER, bad).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields.email").exists()).andExpect(jsonPath("$.fields.membershipId").exists())
                .andExpect(jsonPath("$.fields.mobile").exists());
    }

    @Test
    void aMobileWithoutCountryCodeIs400() throws Exception {
        Map<String, Object> bad = member(email(), mobile());
        bad.put("mobile", "98765 43210");
        provision(PROVISIONER, bad).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        assertThat(auth0.byPhone).isEmpty();
    }

    // --- Security ------------------------------------------------------------------------------------------------------

    @Test
    void internalNeedsAStaffServiceTokenWithGuestsProvision() throws Exception {
        String email = email();
        provision(null, member(email, mobile())).andExpect(status().isUnauthorized());
        provision(TestSupport.staff(List.of("employees.read")), member(email, mobile())).andExpect(status().isForbidden());
        provision(TestSupport.guest(Guest.google("x@example.test", "s")), member(email, mobile())).andExpect(status().isUnauthorized());
        assertThat(auth0.byPhone).isEmpty();
        assertThat(mail.to(email.toLowerCase())).isEmpty();
    }

    @Test
    void auth0AppsAreToldApartByAzp() throws Exception {
        // Same issuer for everyone (2.0-I2, D-369): a machine token from another app, or a guest-api token the staff ERP
        // obtained, must not pass.
        provision(TestSupport.staffFrom("some-other-app", List.of("guests.provision")), member(email(), mobile())).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/portal/me").header("Authorization", "Bearer "
                + TestSupport.guestFrom("erp-web-test", Guest.google("x@example.test", "s-1")))).andExpect(status().isUnauthorized());
        assertThat(auth0.byPhone).isEmpty();
    }

    // --- Own profile and sign-in record (D-128) ------------------------------------------------------------------------

    @Test
    void aMembersFirstSignInConnectsTheRowByTheGuestIdClaim() throws Exception {
        String email = email(), mobile = mobile();
        UUID id = provisioned(email, mobile);
        String subject = auth0.byPhone.get(mobile).subject();
        jdbc.update("UPDATE guest_account SET idp_subject = NULL WHERE guest_id = ?", id);   // e.g. a Keycloak-era member (I8)

        me(Guest.member(subject, id.toString(), mobile, email.toLowerCase(), "sid-a")).andExpect(status().isOk())
                .andExpect(jsonPath("$.guestId").value(id.toString()))
                .andExpect(jsonPath("$.source").value("MEMBERSHIP"))
                .andExpect(jsonPath("$.mobile").value(mobile));
        assertThat(jdbc.queryForObject("SELECT idp_subject FROM guest_account WHERE guest_id = ?", String.class, id)).isEqualTo(subject);
    }

    @Test
    void googleLinkedToAMemberFindsTheMembersRow() throws Exception {
        // After the guest-login Action links Google to the member, tokens carry the member's (primary) sub and guest_id.
        String email = email(), mobile = mobile();
        UUID id = provisioned(email, mobile);
        String subject = auth0.byPhone.get(mobile).subject();
        me(new Guest(subject, id.toString(), email.toLowerCase(), true, null, "sid-g")).andExpect(status().isOk())
                .andExpect(jsonPath("$.guestId").value(id.toString()))
                .andExpect(jsonPath("$.emailVerified").value(true));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM guest_account WHERE email = ?", Integer.class, email.toLowerCase())).isEqualTo(1);
    }

    @Test
    void portalMeNeedsAWebsiteToken() throws Exception {
        mvc.perform(get("/api/v1/portal/me").header("Authorization", "Bearer " + PROVISIONER)).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/portal/me")).andExpect(status().isUnauthorized());
    }

    @Test
    void eachSignInIsRecordedOncePerSessionWithAnAuditEntry() throws Exception {
        String email = email(), mobile = mobile();
        UUID id = provisioned(email, mobile);
        String subject = auth0.byPhone.get(mobile).subject();
        Guest a = Guest.member(subject, id.toString(), mobile, email.toLowerCase(), "sid-a");

        me(a).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("ACTIVE"));
        me(a).andExpect(status().isOk());   // another page, same sign-in
        Map<String, Object> row = jdbc.queryForMap("SELECT * FROM guest_account WHERE guest_id = ?", id);
        assertThat(row.get("sign_in_count")).isEqualTo(1);
        assertThat(row.get("first_signed_in_at")).isNotNull();
        Object first = row.get("first_signed_in_at");

        me(Guest.member(subject, id.toString(), mobile, email.toLowerCase(), "sid-b")).andExpect(status().isOk());   // later
        row = jdbc.queryForMap("SELECT * FROM guest_account WHERE guest_id = ?", id);
        assertThat(row.get("sign_in_count")).isEqualTo(2);
        assertThat(row.get("first_signed_in_at")).isEqualTo(first);
        assertThat(row.get("last_session_id")).isEqualTo("sid-b");
        assertThat(jdbc.queryForList("SELECT action FROM audit_event WHERE entity_id = ? AND action = 'GUEST_SIGNED_IN'", String.class, id))
                .hasSize(2);
        assertThat(jdbc.queryForObject("SELECT actor_label FROM audit_event WHERE entity_id = ? AND action = 'GUEST_SIGNED_IN' LIMIT 1", String.class, id))
                .isEqualTo("guest-web");   // not the Auth0 client id (2.0-I4b)
    }

    @Test
    void aGuestWhoSignedUpWithGoogleGetsAnAccountRow() throws Exception {
        String email = email();
        Guest g = Guest.google(email, "sid-1");
        me(g).andExpect(status().isOk()).andExpect(jsonPath("$.source").value("SELF_REGISTERED"));
        Map<String, Object> row = jdbc.queryForMap("SELECT * FROM guest_account WHERE idp_subject = ?", g.sub());
        assertThat(row.get("email")).isEqualTo(email.toLowerCase());
        assertThat(row.get("email_verified")).isEqualTo(true);
        assertThat(row.get("source")).isEqualTo("SELF_REGISTERED");
        assertThat(row.get("sign_in_count")).isEqualTo(1);
    }

    @Test
    void aDisabledAccountIsRefused() throws Exception {
        Guest g = Guest.google(email(), "sid-1");
        me(g).andExpect(status().isOk());
        jdbc.update("UPDATE guest_account SET status = 'DISABLED' WHERE idp_subject = ?", g.sub());
        me(new Guest(g.sub(), null, g.email(), true, null, "sid-2")).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCOUNT_DISABLED"));
        assertThat(jdbc.queryForObject("SELECT sign_in_count FROM guest_account WHERE idp_subject = ?", Integer.class, g.sub())).isEqualTo(1);
    }

    @Test
    void aRowNeedsAnEmailOrAMobile() {
        // D-384: email is optional, but never both empty (V3 CHECK constraint).
        Instant now = Instant.now();
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> jdbc.update("""
                INSERT INTO guest_account (guest_id, first_name, last_name, source, created_at, updated_at)
                VALUES (?, 'A', 'B', 'SELF_REGISTERED', ?, ?)""", UUID.randomUUID(), java.sql.Timestamp.from(now), java.sql.Timestamp.from(now)))
                .isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
    }

    @Test
    void everythingElseIsClosedButHealth() throws Exception {
        mvc.perform(get("/internal/nothing").header("Authorization", "Bearer " + PROVISIONER)).andExpect(status().isNotFound());
        mvc.perform(get("/somewhere")).andExpect(status().isUnauthorized());
        mvc.perform(get("/actuator/health")).andExpect(status().isOk());
    }
}
