package com.quantumclk.erp.guest.guest;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Component;
import org.springframework.web.util.UriComponentsBuilder;

/**
 * The Gold Member welcome email (2.0 plan §3, 2.7a §4; D-379): Member ID, validity and a "View my card" link to
 * /membership?login_hint=&lt;mobile&gt;, where the member signs in with a WhatsApp code or Google. No password, no code,
 * no one-time token in the email. Sent through the resort SMTP (Gmail for now, D-374).
 * shortcut: sent directly from guest-service; moves to notification-service when that exists (2.6-W5).
 */
@Component
public class WelcomeMailer {

    /** The mail server refused or can't be reached; the account is still ready and "Resend welcome" can retry. */
    public static class Failed extends RuntimeException {
        Failed(Throwable cause) { super("The welcome email could not be sent.", cause); }
    }

    private final JavaMailSender mail;
    private final String from;
    private final String landing;

    WelcomeMailer(JavaMailSender mail, @Value("${erp.mail.from}") String from, @Value("${erp.landing.public-url}") String landing) {
        this.mail = mail;
        this.from = from;
        this.landing = landing.endsWith("/") ? landing.substring(0, landing.length() - 1) : landing;
    }

    /** The page the email opens: the member's card, with the WhatsApp number already filled in on the sign-in page. */
    String cardLink(String mobileE164) {
        // As a URI variable so the "+" is sent as %2B: a bare "+" in a query string is read as a space.
        return UriComponentsBuilder.fromUriString(landing + "/membership").queryParam("login_hint", "{m}").encode()
                .buildAndExpand(mobileE164).toUriString();
    }

    void send(String email, String firstName, String membershipId, String validUntil, String mobileE164) {
        SimpleMailMessage m = new SimpleMailMessage();
        m.setFrom(from);
        m.setTo(email);
        m.setSubject("Welcome to the Golden Hills Privilege Club");
        m.setText("Hi " + firstName + ",\n\n"
                + "Welcome to the Golden Hills Privilege Club.\n\n"
                + "Member ID: " + membershipId + "\n"
                + (validUntil == null || validUntil.isBlank() ? "" : "Valid until: " + validUntil + "\n")
                + "\nView your card:\n" + cardLink(mobileE164) + "\n\n"
                + "To sign in, we send a 6-digit code to your WhatsApp number " + masked(mobileE164) + ". "
                + "You can also use \"Continue with Google\" with this email address.\n\n"
                + "Golden Hills Resort\n");
        try {
            mail.send(m);
        } catch (MailException e) {
            throw new Failed(e);
        }
    }

    /** "+919876543210" → "+91 98******10". */
    static String masked(String e164) {
        return e164 == null || e164.length() < 8 ? "" : e164.substring(0, 3) + " " + e164.substring(3, 5)
                + "*".repeat(e164.length() - 7) + e164.substring(e164.length() - 2);
    }
}
