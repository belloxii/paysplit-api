package com.paysplit.api.auth;

import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.mail.MailException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

/**
 * PaySplit's SMTP delivery adapter. All email leaves the application through this
 * service so sender identity, HTML safety, configuration checks and retry policy
 * are applied consistently. Provider credentials remain in deployment secrets.
 */
@Service
public class EmailDeliveryService {
    private static final int MAX_ATTEMPTS = 2;
    private final ObjectProvider<JavaMailSender> sender;
    private final String from;
    private final String fromName;
    private final String host;
    private final String username;
    private final String password;

    public EmailDeliveryService(ObjectProvider<JavaMailSender> sender,
            @Value("${app.mail.from:no-reply@paysplit.app}") String from,
            @Value("${app.mail.from-name:PaySplit}") String fromName,
            @Value("${spring.mail.host:}") String host,
            @Value("${spring.mail.username:}") String username,
            @Value("${spring.mail.password:}") String password) {
        this.sender = sender;
        this.from = from;
        this.fromName = fromName;
        this.host = host;
        this.username = username;
        this.password = password;
    }

    public void ensureConfigured() {
        if (host.isBlank() || username.isBlank() || password.isBlank()
                || sender.getIfAvailable() == null) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "SMTP delivery is not configured. Set MAIL_HOST, MAIL_USERNAME and MAIL_PASSWORD in the API environment.");
        }
    }

    public void send(String recipient, String subject, String body) {
        ensureConfigured();
        MailException lastFailure = null;
        for (int attempt = 1; attempt <= MAX_ATTEMPTS; attempt++) {
            try {
                sendOnce(recipient, subject, body);
                return;
            } catch (MailException ex) {
                lastFailure = ex;
            }
        }
        throw lastFailure;
    }

    private void sendOnce(String recipient, String subject, String body) {
        try {
            JavaMailSender mailer = sender.getIfAvailable();
            MimeMessage message = mailer.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, "UTF-8");
            helper.setFrom(from, fromName);
            helper.setTo(recipient);
            helper.setSubject(subject);
            helper.setText(body, html(body));
            mailer.send(message);
        } catch (MessagingException | java.io.UnsupportedEncodingException ex) {
            throw new IllegalStateException("Unable to prepare PaySplit email.", ex);
        }
    }

    private String html(String body) {
        String escaped = body == null ? "" : body
                .replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&#39;");
        String paragraphs = escaped.replace("\r\n", "\n").replace("\n\n", "</p><p>")
                .replace("\n", "<br>");
        return "<!doctype html><html><body style=\"margin:0;background:#f4f6fb;font-family:Arial,sans-serif;color:#172033\">"
                + "<div style=\"max-width:600px;margin:32px auto;padding:32px;background:#fff;border-radius:16px\">"
                + "<div style=\"font-size:22px;font-weight:700;color:#172554;margin-bottom:24px\">PaySplit</div>"
                + "<div style=\"font-size:15px;line-height:1.7\"><p>" + paragraphs + "</p></div>"
                + "<hr style=\"border:0;border-top:1px solid #e5e7eb;margin:28px 0\">"
                + "<p style=\"font-size:12px;color:#64748b\">This is an automated message from PaySplit. "
                + "If you did not request this action, you can ignore this email.</p></div></body></html>";
    }
}
