package com.quantumclk.erp.lead.portal;

import com.quantumclk.erp.lead.portal.InquiryService.InquiryReceived;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import java.time.format.DateTimeFormatter;
import java.util.Locale;

/**
 * "We got your inquiry" email to the guest (2.6a-L0, plan §3.1). Sent <b>after</b> the lead is committed and on its
 * own thread, so a slow or broken mail server never delays or loses an inquiry. On failure {@code ack_sent_at} stays
 * empty (a retry job can pick those up later; not built in L0).
 * <p>SMTP: Mailpit in dev (LEAD_SMTP_HOST/PORT); the client's real SMTP is open question Q-024.
 */
@Component
class InquiryAcknowledgement {

    private static final Logger log = LoggerFactory.getLogger(InquiryAcknowledgement.class);
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH);

    private final JavaMailSender mail;
    private final JdbcClient jdbc;
    private final boolean enabled;
    private final String from;
    private final String replyTo;

    InquiryAcknowledgement(JavaMailSender mail, JdbcClient jdbc,
                           @Value("${erp.leads.ack-email.enabled:true}") boolean enabled,
                           @Value("${erp.leads.ack-email.from}") String from,
                           @Value("${erp.leads.ack-email.reply-to:}") String replyTo) {
        this.mail = mail;
        this.jdbc = jdbc;
        this.enabled = enabled;
        this.from = from;
        this.replyTo = replyTo;
    }

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onInquiryReceived(InquiryReceived e) {
        if (!enabled) {
            return;
        }
        SimpleMailMessage m = new SimpleMailMessage();
        m.setFrom(from);
        if (!replyTo.isBlank()) {
            m.setReplyTo(replyTo);
        }
        m.setTo(e.email());
        m.setSubject("We received your inquiry - " + e.reference());
        m.setText(body(e));
        try {
            mail.send(m);
            jdbc.sql("UPDATE lead SET ack_sent_at = now() WHERE id = :id").param("id", e.leadId()).update();
        } catch (MailException ex) {
            // No guest details in the log: the reference is enough to find the lead.
            log.warn("Acknowledgement email for {} not sent: {}", e.reference(), ex.getMessage());
        }
    }

    static String body(InquiryReceived e) {
        InquiryValidator.Valid v = e.inquiry();
        StringBuilder s = new StringBuilder()
                .append("Dear ").append(firstName(e.name())).append(",\n\n")
                .append("Thank you for contacting Golden Hills Resort. We have received your inquiry.\n\n")
                .append("Your reference: ").append(e.reference()).append("\n");
        switch (v.type()) {
            case STAY -> s.append("Stay: ").append(DAY.format(v.checkinDate())).append(" to ").append(DAY.format(v.checkoutDate()))
                    .append(", ").append(v.roomCategory()).append(", ").append(v.guestCount())
                    .append(v.guestCount() == 1 ? " guest\n" : " guests\n");
            case GROUP_EVENT -> s.append("Event: ").append(v.eventType()).append(" on ").append(DAY.format(v.checkinDate()))
                    .append(v.checkoutDate() != null ? " to " + DAY.format(v.checkoutDate()) : "")
                    .append(", about ").append(v.guestCount()).append(" people\n");
            case MEMBERSHIP -> s.append("Topic: Loyalty Membership\n");
            case GENERAL -> s.append("Topic: General question\n");
        }
        return s.append("\nOur team will contact you soon by phone or email. This is not yet a confirmed booking.\n")
                .append("Please quote your reference if you write to us.\n\n")
                .append("Golden Hills Resort\n")
                .append("(This is an automatic message.)\n")
                .toString();
    }

    private static String firstName(String name) {
        String t = name.trim();
        int space = t.indexOf(' ');
        return space > 0 ? t.substring(0, space) : t;
    }
}
