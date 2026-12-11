package com.quantumclk.erp.access.identity;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;

import static org.assertj.core.api.Assertions.assertThat;

class InviteMailerTest {

    /** 2.0 §11 #9 (SECURITY-TESTS §6): the email names the role and carries the one-time link, never a password or a code. */
    @Test
    void theInviteNamesTheRoleAndHoldsNoPasswordOrCode() {
        JavaMailSender sender = org.mockito.Mockito.mock(JavaMailSender.class);
        String link = "https://goldenhills-dev.us.auth0.com/lo/reset?ticket=abc123XYZ#";
        new InviteMailer(sender, "no-reply@goldenhills.local").send("asha@example.com", "Asha", "SALES_EXECUTIVE", "ashish", link);

        ArgumentCaptor<SimpleMailMessage> sent = ArgumentCaptor.forClass(SimpleMailMessage.class);
        org.mockito.Mockito.verify(sender).send(sent.capture());
        String text = sent.getValue().getText();
        assertThat(text).contains("as Sales Executive by ashish").contains(link).contains("works once and expires in 72 hours");
        String withoutLink = text.replace(link, "");
        assertThat(withoutLink).doesNotContainPattern("\\b\\d{6}\\b")      // no OTP-like code
                .doesNotContainIgnoringCase("password:").doesNotContainIgnoringCase("temporary password")
                .doesNotContainIgnoringCase("otp").doesNotContainIgnoringCase("one-time code");
    }

    @Test
    void namesThePersonWhoAddedTheEmployeeButNotSystemJobs() {
        assertThat(InviteMailer.byWhom("rohan.admin")).isEqualTo(" by rohan.admin");
        assertThat(InviteMailer.byWhom("SYSTEM_SYNC")).isEmpty();
        assertThat(InviteMailer.byWhom("SYSTEM_BOOTSTRAP")).isEmpty();
        assertThat(InviteMailer.byWhom(null)).isEmpty();
    }
}
