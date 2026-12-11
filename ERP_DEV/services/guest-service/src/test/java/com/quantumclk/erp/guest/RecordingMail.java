package com.quantumclk.erp.guest;

import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSenderImpl;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Keeps every welcome email instead of sending it; {@code broken} makes the mail server refuse. */
public class RecordingMail extends JavaMailSenderImpl {
    public final List<SimpleMailMessage> sent = Collections.synchronizedList(new ArrayList<>());
    public volatile boolean broken;

    /** Emails to exactly this address (tests run in parallel with others: never count all emails, L-7). */
    public List<SimpleMailMessage> to(String email) {
        return sent.stream().filter(m -> m.getTo() != null && List.of(m.getTo()).contains(email)).toList();
    }

    @Override
    public void send(SimpleMailMessage... messages) {
        if (broken) throw new MailSendException("smtp down");
        sent.addAll(List.of(messages));
    }
}
