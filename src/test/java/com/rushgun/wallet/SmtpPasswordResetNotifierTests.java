package com.rushgun.wallet;

import com.rushgun.wallet.service.SmtpPasswordResetNotifier;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;

import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class SmtpPasswordResetNotifierTests {

    @Test
    void sendsResetEmailWithLinkAndToken() {
        JavaMailSender mailSender = mock(JavaMailSender.class);
        SmtpPasswordResetNotifier notifier = new SmtpPasswordResetNotifier(
                mailSender,
                "no-reply@rushwallet.test",
                "http://localhost:5173/"
        );

        notifier.sendResetToken("user@example.com", "raw-token-123", LocalDateTime.of(2026, 12, 5, 17, 30));

        ArgumentCaptor<SimpleMailMessage> captor = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(mailSender).send(captor.capture());

        SimpleMailMessage msg = captor.getValue();
        assertEquals("no-reply@rushwallet.test", msg.getFrom());
        assertNotNull(msg.getTo());
        assertEquals("user@example.com", msg.getTo()[0]);
        assertEquals("RushWallet Password Reset", msg.getSubject());
        assertNotNull(msg.getText());
        assertTrue(msg.getText().contains("http://localhost:5173/reset-password?token=raw-token-123"));
    }
}
