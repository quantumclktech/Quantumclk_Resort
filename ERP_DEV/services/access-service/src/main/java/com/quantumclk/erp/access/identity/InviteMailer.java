package com.quantumclk.erp.access.identity;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * The "you've been added to the Golden Hills ERP" email (2.0 plan §2A step 2) with the one-time setup link.
 * shortcut: sent directly from access-service; moves to notification-service when that exists (2.6-W5, D-371).
 */
@Component
public class InviteMailer {

    /** Display names for the email; job role codes stay in the data. */
    static final Map<String, String> ROLE_NAMES = Map.of("ADMIN", "Administrator", "MANAGER", "Manager", "SALES_ADMIN", "Sales Admin",
            "MEMBERSHIP", "Membership", "SALES_EXECUTIVE", "Sales Executive",
            "HOUSEKEEPING_SUPERVISOR", "Housekeeping Supervisor", "HOUSEKEEPER", "Housekeeper");   // 2.3-M5, D-481

    private final JavaMailSender mail;
    private final String from;

    InviteMailer(JavaMailSender mail, @Value("${erp.mail.from}") String from) {
        this.mail = mail;
        this.from = from;
    }

    /** @throws IdentityAdmin.EmailFailed when the mail server refuses or can't be reached. */
    public void send(String email, String firstName, String jobRole, String invitedBy, String link) {
        SimpleMailMessage m = new SimpleMailMessage();
        m.setFrom(from);
        m.setTo(email);
        m.setSubject("You've been added to the Golden Hills ERP");
        m.setText("Hi " + firstName + ",\n\n"
                + "You've been added to the Golden Hills ERP as " + ROLE_NAMES.getOrDefault(jobRole, jobRole) + byWhom(invitedBy) + ".\n"
                + "Set your password to get started:\n\n" + link + "\n\n"
                + "This link works once and expires in 72 hours. If it has expired, ask your administrator to resend it.\n\n"
                + "Golden Hills Resort\n");
        try {
            mail.send(m);
        } catch (MailException e) {
            throw new IdentityAdmin.EmailFailed("The invite email could not be sent.", e);
        }
    }

    /** System jobs (SYSTEM_SYNC, SYSTEM_BOOTSTRAP) aren't people: the sentence then leaves out "by …". */
    static String byWhom(String invitedBy) {
        return invitedBy == null || invitedBy.startsWith("SYSTEM_") ? "" : " by " + invitedBy;
    }
}
