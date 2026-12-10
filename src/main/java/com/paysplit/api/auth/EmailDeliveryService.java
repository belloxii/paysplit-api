package com.paysplit.api.auth;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
public class EmailDeliveryService {
    private final ObjectProvider<JavaMailSender> sender;
    private final String from;
    private final String host;
    public EmailDeliveryService(ObjectProvider<JavaMailSender> sender,
            @Value("${app.mail.from:no-reply@paysplit.local}") String from,
            @Value("${spring.mail.host:}") String host) {
        this.sender=sender; this.from=from; this.host=host;
    }
    public void ensureConfigured() {
        if (host == null || host.isBlank() || sender.getIfAvailable() == null) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Email delivery is not configured. Set MAIL_HOST and the mail credentials before using this workflow.");
        }
    }
    public void send(String recipient, String subject, String body) {
        ensureConfigured();
        JavaMailSender mailer=sender.getIfAvailable();
        SimpleMailMessage message=new SimpleMailMessage();
        message.setFrom(from); message.setTo(recipient); message.setSubject(subject); message.setText(body);
        mailer.send(message);
    }
}