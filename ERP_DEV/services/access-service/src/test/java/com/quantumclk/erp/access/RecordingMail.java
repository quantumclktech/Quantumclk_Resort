package com.quantumclk.erp.access;

import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSenderImpl;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Keeps every invite email instead of sending it; {@code broken} makes the mail server refuse (F4). */
public class RecordingMail extends JavaMailSenderImpl {
    public final List<SimpleMailMessage> sent = Collections.synchronizedList(new ArrayList<>());
    public volatile boolean broken;

    public List<SimpleMailMessage> to(String email) {
        return sent.stream().filter(m -> m.getTo() != null && List.of(m.getTo()).contains(email)).toList();
    }

    @Override
    public void send(SimpleMailMessage... messages) {
        if (broken) throw new MailSendException("smtp down");
        sent.addAll(List.of(messages));
    }
}
