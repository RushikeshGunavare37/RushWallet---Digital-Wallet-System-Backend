package com.rushgun.wallet.service;

import com.rushgun.wallet.exception.ApiException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.context.annotation.Primary;
import org.springframework.http.HttpStatus;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

@Service
@Primary
@ConditionalOnExpression("!'${spring.mail.username:}'.trim().isEmpty() && !'${spring.mail.password:}'.trim().isEmpty()")
public class SmtpPasswordResetNotifier implements PasswordResetNotifier {

    private static final Logger log = LoggerFactory.getLogger(SmtpPasswordResetNotifier.class);
    private static final DateTimeFormatter FORMATTER = DateTimeFormatter.ofPattern("MMM dd, yyyy HH:mm");

    private final JavaMailSender mailSender;
    private final String fromAddress;
    private final String frontendBaseUrl;

    public SmtpPasswordResetNotifier(
            JavaMailSender mailSender,
            @Value("${app.mail.from:${spring.mail.username}}") String fromAddress,
            @Value("${app.frontend.base-url:http://localhost:5173}") String frontendBaseUrl) {
        this.mailSender = mailSender;
        this.fromAddress = fromAddress;
        this.frontendBaseUrl = frontendBaseUrl.replaceAll("/+$", "");
    }

    @Override
    public void sendResetToken(String email, String rawToken, LocalDateTime expiresAt) {
        String resetLink = frontendBaseUrl + "/reset-password?token=" + rawToken;

        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(fromAddress);
        message.setTo(email);
        message.setSubject("RushWallet Password Reset");
        message.setText(
                "Hello,\n\n"
                        + "We received a request to reset your RushWallet password.\n\n"
                        + "Reset your password using this link:\n"
                        + resetLink + "\n\n"
                        + "Or paste this reset token on the Reset Password page:\n"
                        + rawToken + "\n\n"
                        + "This token expires at " + expiresAt.format(FORMATTER) + ".\n"
                        + "If you did not request this, you can safely ignore this email.\n\n"
                        + "— RushWallet"
        );

        try {
            mailSender.send(message);
            log.info("Sent password reset email to {}", email);
        } catch (MailException ex) {
            log.error("Failed to send password reset email to {}", email, ex);
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "Unable to send password reset email right now");
        }
    }
}
