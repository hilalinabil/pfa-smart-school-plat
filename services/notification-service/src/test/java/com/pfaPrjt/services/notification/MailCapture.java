package com.pfaPrjt.services.notification;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;

import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSenderImpl;

import jakarta.mail.internet.MimeMessage;

/** Test SMTP: records the messages instead of sending them; can fail the next N sends. */
public class MailCapture extends JavaMailSenderImpl {

    private final List<MimeMessage> sent = new CopyOnWriteArrayList<>();
    private final AtomicInteger failuresLeft = new AtomicInteger();
    private final AtomicInteger attempts = new AtomicInteger();

    @Override
    public void send(MimeMessage... messages) {
        attempts.incrementAndGet();
        if (failuresLeft.getAndUpdate(n -> Math.max(0, n - 1)) > 0) {
            throw new MailSendException("Connection refused (test)");
        }
        sent.addAll(List.of(messages));
    }

    public List<MimeMessage> sent() {
        return sent;
    }

    public int attempts() {
        return attempts.get();
    }

    public void failNext(int count) {
        failuresLeft.set(count);
    }

    public void reset() {
        sent.clear();
        failuresLeft.set(0);
        attempts.set(0);
    }
}
