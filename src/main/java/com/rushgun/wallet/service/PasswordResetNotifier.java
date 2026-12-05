package com.rushgun.wallet.service;

import java.time.LocalDateTime;

public interface PasswordResetNotifier {
    void sendResetToken(String email, String rawToken, LocalDateTime expiresAt);
}
