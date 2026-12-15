package com.quantumclk.erp.lead;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 2.6a-L0 intake (plan §8 "Intake" + "Scope"): POST /api/v1/portal/inquiries and GET /api/v1/portal/inquiries/me
 * against a real PostgreSQL 18 with the production migrations.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestSupport.class)
class PortalInquiryIntakeTest {

    static final String URL = "/api/v1/portal/inquiries";
    static final LocalDate TODAY = LocalDate.now(ZoneId.of("Asia/Kolkata"));

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired JsonMapper json;
    @MockitoBean JavaMailSender mail;

    @BeforeEach
    void clean() {
        jdbc.update("DELETE FROM lead_activity");
        jdbc.update("DELETE FROM lead_consent");
        jdbc.update("DELETE FROM lead");
    }

    // ---------- helpers ----------

    ObjectNode stay(String email) {
        ObjectNode n = json.createObjectNode();
        n.put("type", "STAY");
        n.put("name", "Asha Rao");
        n.put("email", email);
        n.put("phone", "+91 98450 11223");
        n.put("checkinDate", TODAY.plusDays(10).toString());
        n.put("checkoutDate", TODAY.plusDays(12).toString());
        n.put("roomCategory", "Wooden Cottage");
        n.put("guestCount", 2);
        n.put("notes", "Anniversary trip");
        n.put("consent", true);
        return n;
    }

    MockHttpServletRequestBuilder submit(JsonNode body) {
        return post(URL).contentType(MediaType.APPLICATION_JSON).content(body.toString());
    }

    JsonNode body(MvcResult r) throws Exception {
        return json.readTree(r.getResponse().getContentAsString());
    }

    long leads() {
        return jdbc.queryForObject("SELECT count(*) FROM lead", Long.class);
    }

    /**
     * Acknowledgement emails go out after commit on another thread, so a mail from the previous test can still arrive
     * during this one. Every mail assertion therefore names the recipient.
     */
    static boolean isTo(SimpleMailMessage m, String email) {
        return m != null && m.getTo() != null && Arrays.asList(m.getTo()).contains(email);
    }

    /** Waits up to 5 s for the acknowledgement to {@code email} and returns it. */
    SimpleMailMessage awaitMailTo(String email) {
        verify(mail, timeout(5000).atLeastOnce()).send(argThat((SimpleMailMessage m) -> isTo(m, email)));
        ArgumentCaptor<SimpleMailMessage> sent = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(mail, atLeastOnce()).send(sent.capture());
        return sent.getAllValues().stream().filter(m -> isTo(m, email)).findFirst().orElseThrow();
    }

    // ---------- happy path ----------

    @Test
    void stayInquiryIsSavedWithReferenceConsentAndAcknowledgement() throws Exception {
        JsonNode r = body(mvc.perform(submit(stay("asha@example.com")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("NEW"))
                .andExpect(jsonPath("$.type").value("STAY"))
                .andExpect(jsonPath("$.roomCategory").value("Wooden Cottage"))
                .andReturn());
        String ref = r.get("publicReference").asString();
        assertThat(ref).matches("GHR-L-\\d{6}");

        assertThat(jdbc.queryForObject("SELECT type || '/' || source || '/' || is_sample FROM lead WHERE public_reference = ?",
                String.class, ref)).isEqualTo("STAY/WEBSITE/false");
        assertThat(jdbc.queryForObject("""
                SELECT c.notice_version || '/' || c.method FROM lead_consent c JOIN lead l ON l.id = c.lead_id
                 WHERE l.public_reference = ?""", String.class, ref)).isEqualTo("inquiry-v0-placeholder/WEB");

        SimpleMailMessage ack = awaitMailTo("asha@example.com");
        assertThat(ack.getTo()).containsExactly("asha@example.com");
        assertThat(ack.getSubject()).contains(ref);
        assertThat(ack.getText()).contains(ref).contains("Asha");
        // ack_sent_at is written after the mail went out
        for (int i = 0; i < 50 && jdbc.queryForObject("SELECT count(*) FROM lead WHERE ack_sent_at IS NOT NULL", Long.class) == 0; i++) {
            Thread.sleep(100);
        }
        assertThat(jdbc.queryForObject("SELECT count(*) FROM lead WHERE ack_sent_at IS NOT NULL", Long.class)).isEqualTo(1);
    }

    @Test
    void typeDefaultsToStayForOlderClients() throws Exception {
        ObjectNode b = stay("old@example.com");
        b.remove("type");
        mvc.perform(submit(b)).andExpect(status().isCreated()).andExpect(jsonPath("$.type").value("STAY"));
    }

    @Test
    void mailFailureNeverLosesTheLead() throws Exception {
        doThrow(new org.springframework.mail.MailSendException("SMTP down")).when(mail).send(any(SimpleMailMessage.class));
        mvc.perform(submit(stay("nomail@example.com"))).andExpect(status().isCreated());
        verify(mail, timeout(5000)).send(argThat((SimpleMailMessage m) -> isTo(m, "nomail@example.com")));
        assertThat(leads()).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM lead WHERE ack_sent_at IS NULL", Long.class)).isEqualTo(1);
    }

    // ---------- required fields per type (D-207) ----------

    @Test
    void consentIsRequired() throws Exception {
        ObjectNode b = stay("a@example.com");
        b.put("consent", false);
        mvc.perform(submit(b)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.fields.consent").exists());
        b.remove("consent");
        mvc.perform(submit(b)).andExpect(status().isBadRequest()).andExpect(jsonPath("$.fields.consent").exists());
        assertThat(leads()).isZero();
    }

    @Test
    void stayNeedsDatesRoomAndGuests() throws Exception {
        ObjectNode b = stay("a@example.com");
        b.remove("checkinDate");
        b.remove("roomCategory");
        b.remove("guestCount");
        mvc.perform(submit(b)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields.checkinDate").exists())
                .andExpect(jsonPath("$.fields.roomCategory").exists())
                .andExpect(jsonPath("$.fields.guestCount").exists());
    }

    @Test
    void stayDatesMustMakeSense() throws Exception {
        ObjectNode past = stay("a@example.com");
        past.put("checkinDate", TODAY.minusDays(1).toString());
        mvc.perform(submit(past)).andExpect(status().isBadRequest()).andExpect(jsonPath("$.fields.checkinDate").exists());

        ObjectNode backwards = stay("a@example.com");
        backwards.put("checkoutDate", TODAY.plusDays(10).toString());   // same day as check-in
        mvc.perform(submit(backwards)).andExpect(status().isBadRequest()).andExpect(jsonPath("$.fields.checkoutDate").exists());
        assertThat(leads()).isZero();
    }

    @Test
    void contactDetailsAreChecked() throws Exception {
        ObjectNode b = stay("not-an-email");
        b.put("phone", "12");
        b.put("name", " ");
        mvc.perform(submit(b)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields.email").exists())
                .andExpect(jsonPath("$.fields.phone").exists())
                .andExpect(jsonPath("$.fields.name").exists());
    }

    @Test
    void groupEventNeedsDateHeadcountAndEventType() throws Exception {
        ObjectNode b = json.createObjectNode();
        b.put("type", "GROUP_EVENT");
        b.put("name", "Corporate Offsite Co");
        b.put("email", "events@example.com");
        b.put("phone", "9845011223");
        b.put("consent", true);
        mvc.perform(submit(b)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields.checkinDate").exists())
                .andExpect(jsonPath("$.fields.guestCount").exists())
                .andExpect(jsonPath("$.fields.eventType").exists());

        b.put("checkinDate", TODAY.plusDays(40).toString());
        b.put("guestCount", 60);
        b.put("eventType", "Corporate offsite");
        mvc.perform(submit(b)).andExpect(status().isCreated()).andExpect(jsonPath("$.type").value("GROUP_EVENT"));
    }

    @Test
    void membershipInquiryNeedsNoDates() throws Exception {
        ObjectNode b = json.createObjectNode();
        b.put("type", "MEMBERSHIP");
        b.put("name", "Vikram Shah");
        b.put("email", "vikram@example.com");
        b.put("phone", "+91 90000 12345");
        b.put("notes", "Interest: Family stays. Group: Individual / Family");
        b.put("consent", true);
        mvc.perform(submit(b)).andExpect(status().isCreated()).andExpect(jsonPath("$.type").value("MEMBERSHIP"));
    }

    @Test
    void generalInquiryNeedsAMessage() throws Exception {
        ObjectNode b = json.createObjectNode();
        b.put("type", "GENERAL");
        b.put("name", "Meera");
        b.put("email", "meera@example.com");
        b.put("phone", "9000012345");
        b.put("consent", true);
        mvc.perform(submit(b)).andExpect(status().isBadRequest()).andExpect(jsonPath("$.fields.notes").exists());
        b.put("notes", "Do you allow pets?");
        mvc.perform(submit(b)).andExpect(status().isCreated());
    }

    @Test
    void unknownTypeOrBrokenJsonIs400() throws Exception {
        ObjectNode b = stay("a@example.com");
        b.put("type", "WEDDING");
        mvc.perform(submit(b)).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        mvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content("{not json"))
                .andExpect(status().isBadRequest());
    }

    // ---------- spam and duplicates (D-208) ----------

    @Test
    void honeypotIsSilentlyAcceptedButNotStored() throws Exception {
        ObjectNode b = stay("bot@example.com");
        b.put("website", "http://spam.example");
        mvc.perform(submit(b)).andExpect(status().isCreated())
                .andExpect(jsonPath("$.publicReference").exists());
        assertThat(leads()).isZero();
        verify(mail, after(500).never()).send(argThat((SimpleMailMessage m) -> isTo(m, "bot@example.com")));
    }

    @Test
    void repeatWithin24hJoinsTheOpenLeadAndRevealsNothingStored() throws Exception {
        String first = body(mvc.perform(submit(stay("dup@example.com"))).andExpect(status().isCreated()).andReturn())
                .get("publicReference").asString();

        // Same guest by email (other case) and a different phone format, different notes
        ObjectNode again = stay("DUP@Example.com");
        again.put("phone", "919845011223");
        again.put("notes", "Second try");
        JsonNode r = body(mvc.perform(submit(again)).andExpect(status().isCreated()).andReturn());

        assertThat(r.get("publicReference").asString()).isEqualTo(first);
        assertThat(r.get("notes").asString()).isEqualTo("Second try");          // echo of what was just sent
        assertThat(r.toString()).doesNotContain("Anniversary trip");              // never the stored lead
        assertThat(leads()).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM lead_activity WHERE kind = 'DUPLICATE_SUBMISSION'", Long.class))
                .isEqualTo(1);

        // Same phone, other email → also the same lead
        ObjectNode byPhone = stay("other@example.com");
        byPhone.put("phone", "+91-98450-11223");
        assertThat(body(mvc.perform(submit(byPhone)).andReturn()).get("publicReference").asString()).isEqualTo(first);
        assertThat(leads()).isEqualTo(1);
    }

    @Test
    void repeatAfter24hOrOnAClosedLeadIsANewLead() throws Exception {
        mvc.perform(submit(stay("late@example.com"))).andExpect(status().isCreated());
        jdbc.update("UPDATE lead SET created_at = now() - INTERVAL '25 hours'");
        mvc.perform(submit(stay("late@example.com"))).andExpect(status().isCreated());
        assertThat(leads()).isEqualTo(2);

        jdbc.update("UPDATE lead SET created_at = now(), status = 'LOST'");
        mvc.perform(submit(stay("late@example.com"))).andExpect(status().isCreated());
        assertThat(leads()).isEqualTo(3);
    }

    @Test
    void referencesAreUniqueAndGapFreeUnderParallelLoad() throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(8);
        try {
            List<Callable<String>> jobs = new ArrayList<>();
            for (int i = 0; i < 20; i++) {
                String email = "p" + i + "@example.com";
                String phone = "90000" + String.format("%05d", i);
                jobs.add(() -> {
                    ObjectNode b = stay(email);
                    b.put("phone", phone);
                    return body(mvc.perform(submit(b)).andExpect(status().isCreated()).andReturn())
                            .get("publicReference").asString();
                });
            }
            List<Long> numbers = new ArrayList<>();
            for (Future<String> f : pool.invokeAll(jobs)) {
                numbers.add(Long.parseLong(f.get().substring("GHR-L-".length())));
            }
            numbers.sort(Long::compare);
            assertThat(numbers).doesNotHaveDuplicates();
            assertThat(numbers.getLast() - numbers.getFirst()).isEqualTo(19);
        } finally {
            pool.shutdownNow();
        }
    }

    // ---------- signed-in guests and scope ----------

    @Test
    void signedInGuestSeesOnlyTheirOwnInquiries() throws Exception {
        String asha = "guest-" + UUID.randomUUID();
        String ravi = "guest-" + UUID.randomUUID();
        mvc.perform(submit(stay("asha@example.com")).header("Authorization", "Bearer " + TestSupport.guest(asha)))
                .andExpect(status().isCreated());
        ObjectNode r = stay("ravi@example.com");
        r.put("phone", "9111122222");
        mvc.perform(submit(r).header("Authorization", "Bearer " + TestSupport.guest(ravi))).andExpect(status().isCreated());
        ObjectNode anon = stay("anon@example.com");
        anon.put("phone", "9333344444");
        mvc.perform(submit(anon)).andExpect(status().isCreated());

        JsonNode mine = body(mvc.perform(get(URL + "/me").header("Authorization", "Bearer " + TestSupport.guest(asha)))
                .andExpect(status().isOk()).andReturn());
        assertThat(mine).hasSize(1);
        assertThat(mine.get(0).get("roomCategory").asString()).isEqualTo("Wooden Cottage");
        assertThat(mine.get(0).has("claimedBy")).isFalse();   // staff usernames are internal
        assertThat(jdbc.queryForObject("SELECT count(*) FROM lead WHERE guest_account_id IS NULL", Long.class)).isEqualTo(1);
    }

    @Test
    void myInquiriesNeedsAGuestToken() throws Exception {
        mvc.perform(get(URL + "/me")).andExpect(status().isUnauthorized());
        mvc.perform(get(URL + "/me").header("Authorization", "Bearer " + TestSupport.staff("ADMIN")))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void aStaffOrBrokenTokenOnTheIntakeIs401() throws Exception {
        mvc.perform(submit(stay("s@example.com")).header("Authorization", "Bearer " + TestSupport.staff("ADMIN")))
                .andExpect(status().isUnauthorized());
        mvc.perform(submit(stay("s@example.com")).header("Authorization", "Bearer not-a-jwt"))
                .andExpect(status().isUnauthorized());
        assertThat(leads()).isZero();
    }

    @Test
    void aGuestTokenCannotReachTheSalesApi() throws Exception {
        mvc.perform(get("/api/v1/sales/leads").header("Authorization", "Bearer " + TestSupport.guest("g-1")))
                .andExpect(status().isUnauthorized());
    }

    // ---------- Auth0: one issuer for everyone, apps told apart by audience + azp (2.0-I2, D-369) ----------

    @Test
    void aStaffTokenFromTheErpReachesTheSalesApi() throws Exception {
        mvc.perform(get("/api/v1/sales/leads").header("Authorization", "Bearer " + TestSupport.staff("ADMIN", "leads.read_team", "leads.report")))
                .andExpect(status().isOk());
    }

    @Test
    void anErpApiTokenObtainedByTheWebsiteIsRefused() throws Exception {
        // Auth0 lets any first-party app ask for any API: the website could request aud erp-api. azp stops it.
        String t = TestSupport.sign(TestSupport.claims("google-oauth2|1", SecurityConfig.STAFF_AUDIENCE, TestSupport.GUEST_APP)
                .claim(SecurityConfig.ROLES_CLAIM, List.of("ADMIN")).build(), TestSupport.KEY);
        mvc.perform(get("/api/v1/sales/leads").header("Authorization", "Bearer " + t)).andExpect(status().isUnauthorized());
    }

    @Test
    void aGuestApiTokenObtainedByTheErpIsRefusedOnThePortal() throws Exception {
        String t = TestSupport.sign(TestSupport.claims("auth0|1", SecurityConfig.GUEST_AUDIENCE, TestSupport.STAFF_APP).build(), TestSupport.KEY);
        mvc.perform(get(URL + "/me").header("Authorization", "Bearer " + t)).andExpect(status().isUnauthorized());
    }

    @Test
    void aTokenFromAnotherIssuerOrKeyIsRefused() throws Exception {
        String otherIssuer = TestSupport.sign(TestSupport.claims("auth0|1", SecurityConfig.STAFF_AUDIENCE, TestSupport.STAFF_APP)
                .issuer("https://someone-else.example/").claim(SecurityConfig.ROLES_CLAIM, List.of("ADMIN")).build(), TestSupport.KEY);
        String otherKey = TestSupport.sign(TestSupport.claims("auth0|1", SecurityConfig.STAFF_AUDIENCE, TestSupport.STAFF_APP)
                .claim(SecurityConfig.ROLES_CLAIM, List.of("ADMIN")).build(), TestSupport.OTHER_KEY);
        for (String t : List.of(otherIssuer, otherKey)) {
            mvc.perform(get("/api/v1/sales/leads").header("Authorization", "Bearer " + t)).andExpect(status().isUnauthorized());
        }
    }
}
