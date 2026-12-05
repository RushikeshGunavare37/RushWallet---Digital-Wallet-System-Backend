package com.rushgun.wallet.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;

@Component
public class LoggingPasswordResetNotifier implements PasswordResetNotifier {

    private static final Logger log = LoggerFactory.getLogger(LoggingPasswordResetNotifier.class);

    @Override
    public void sendResetToken(String email, String rawToken, LocalDateTime expiresAt) {
        log.info("Password reset requested for email={} expiresAt={} (configure an SMTP/SMS PasswordResetNotifier bean for production delivery)",
                email, expiresAt);
        log.debug("Development password reset token for {}: {}", email, rawToken);
    }
}
