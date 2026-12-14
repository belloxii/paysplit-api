package com.paysplit.api.auth;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import jakarta.mail.Multipart;
import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import java.util.Properties;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.web.server.ResponseStatusException;

class EmailDeliveryServiceTest {
    @SuppressWarnings("unchecked")
    private ObjectProvider<JavaMailSender> provider(JavaMailSender sender) {
        ObjectProvider<JavaMailSender> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(sender);
        return provider;
    }

    private MimeMessage message() {
        return new MimeMessage(Session.getInstance(new Properties()));
    }

    private String collectText(Object content) throws Exception {
        if (content instanceof Multipart multipart) {
            StringBuilder result = new StringBuilder();
            for (int i = 0; i < multipart.getCount(); i++) {
                result.append(collectText(multipart.getBodyPart(i).getContent()));
            }
            return result.toString();
        }
        return content instanceof String text ? text : "";
    }

    @Test
    void sendsBrandedMultipartEmailWithPlainTextAndEscapedHtml() throws Exception {
        JavaMailSender sender = mock(JavaMailSender.class);
        when(sender.createMimeMessage()).thenReturn(message());
        EmailDeliveryService service = new EmailDeliveryService(
                provider(sender), "verified@example.test", "PaySplit", "smtp.example.test",
                "smtp-user", "smtp-password");

        service.send("person@example.test", "Verify your email", "Hello <user>\n\nOpen your link.");

        var captor = org.mockito.ArgumentCaptor.forClass(MimeMessage.class);
        verify(sender).send(captor.capture());
        MimeMessage sent = captor.getValue();
        assertEquals("Verify your email", sent.getSubject());
        assertEquals("person@example.test", sent.getAllRecipients()[0].toString());
        assertTrue(sent.getFrom()[0].toString().contains("verified@example.test"));
        String bodies = collectText(sent.getContent());
        assertTrue(bodies.contains("Hello <user>"));
        assertTrue(bodies.contains("Hello &lt;user&gt;"));
        assertTrue(bodies.contains("PaySplit"));
    }

    @Test
    void rejectsAccountActionWhenSmtpIsNotConfigured() {
        EmailDeliveryService service = new EmailDeliveryService(
                provider(null), "no-reply@example.test", "PaySplit", "", "", "");

        ResponseStatusException error = assertThrows(ResponseStatusException.class, service::ensureConfigured);
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, error.getStatusCode());
    }

    @Test
    void retriesOneTransientSmtpFailure() {
        JavaMailSender sender = mock(JavaMailSender.class);
        when(sender.createMimeMessage()).thenAnswer(invocation -> message());
        doThrow(new MailSendException("relay unavailable"))
                .when(sender).send(any(MimeMessage.class));
        EmailDeliveryService service = new EmailDeliveryService(
                provider(sender), "verified@example.test", "PaySplit", "smtp.example.test",
                "smtp-user", "smtp-password");

        service.send("person@example.test", "Notice", "A test message.");

        verify(sender, times(2)).send(any(MimeMessage.class));
    }
}
