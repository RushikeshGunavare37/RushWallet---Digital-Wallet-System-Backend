package com.rushgun.wallet.service;

import com.rushgun.wallet.dto.AuthDtos.AuthResponse;
import com.rushgun.wallet.dto.AuthDtos.ChangePasswordRequest;
import com.rushgun.wallet.dto.AuthDtos.ForgotPasswordRequest;
import com.rushgun.wallet.dto.AuthDtos.LoginRequest;
import com.rushgun.wallet.dto.AuthDtos.RefreshTokenRequest;
import com.rushgun.wallet.dto.AuthDtos.RegisterRequest;
import com.rushgun.wallet.dto.AuthDtos.ResetPasswordRequest;
import com.rushgun.wallet.dto.AuthDtos.UpdateProfileRequest;
import com.rushgun.wallet.dto.AuthDtos.UserProfileResponse;
import com.rushgun.wallet.entity.AppUser;
import com.rushgun.wallet.entity.PasswordResetToken;
import com.rushgun.wallet.entity.RefreshToken;
import com.rushgun.wallet.entity.Role;
import com.rushgun.wallet.entity.Wallet;
import com.rushgun.wallet.exception.ApiException;
import com.rushgun.wallet.repository.PasswordResetTokenRepository;
import com.rushgun.wallet.repository.RefreshTokenRepository;
import com.rushgun.wallet.repository.UserRepository;
import com.rushgun.wallet.repository.WalletRepository;
import com.rushgun.wallet.security.JwtService;
import com.rushgun.wallet.util.HashUtils;
import com.rushgun.wallet.util.ValidationUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Base64;

@Service
public class AuthService {

    private static final Logger log = LoggerFactory.getLogger(AuthService.class);
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final UserRepository users;
    private final WalletRepository wallets;
    private final RefreshTokenRepository refreshTokens;
    private final PasswordResetTokenRepository resetTokens;
    private final PasswordEncoder encoder;
    private final AuthenticationManager authManager;
    private final JwtService jwt;
    private final PasswordResetNotifier passwordResetNotifier;
    private final long refreshExpirationMs;
    private final long resetTokenExpirationMinutes;

    public AuthService(
            UserRepository users,
            WalletRepository wallets,
            RefreshTokenRepository refreshTokens,
            PasswordResetTokenRepository resetTokens,
            PasswordEncoder encoder,
            AuthenticationManager authManager,
            JwtService jwt,
            PasswordResetNotifier passwordResetNotifier,
            @Value("${app.jwt.refresh-expiration-ms:604800000}") long refreshExpirationMs,
            @Value("${app.auth.reset-token-expiration-minutes:15}") long resetTokenExpirationMinutes) {
        this.users = users;
        this.wallets = wallets;
        this.refreshTokens = refreshTokens;
        this.resetTokens = resetTokens;
        this.encoder = encoder;
        this.authManager = authManager;
        this.jwt = jwt;
        this.passwordResetNotifier = passwordResetNotifier;
        this.refreshExpirationMs = refreshExpirationMs;
        this.resetTokenExpirationMinutes = resetTokenExpirationMinutes;
    }

    @Transactional
    public AuthResponse register(RegisterRequest r) {
        if (r == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Registration request is required");
        }
        String name = ValidationUtils.normalizeName(r.name());
        String email = ValidationUtils.normalizeEmail(r.email());
        String mobileNumber = ValidationUtils.normalizeMobileNumber(r.mobileNumber());
        LocalDate birthDate = ValidationUtils.validateBirthDate(r.birthDate());

        if (users.existsByEmail(email)) {
            throw new ApiException(HttpStatus.CONFLICT, "Email is already registered");
        }
        if (users.existsByMobileNumber(mobileNumber)) {
            throw new ApiException(HttpStatus.CONFLICT, "Mobile number is already registered");
        }

        try {
            AppUser user = users.save(
                    new AppUser(name, email, mobileNumber, birthDate, encoder.encode(r.password()), Role.USER)
            );
            wallets.save(new Wallet(user));
            log.info("Registered new user id={} email={}", user.getId(), user.getEmail());
            return issueSession(user);
        } catch (DataIntegrityViolationException ex) {
            if (users.existsByMobileNumber(mobileNumber)) {
                throw new ApiException(HttpStatus.CONFLICT, "Mobile number is already registered");
            }
            throw new ApiException(HttpStatus.CONFLICT, "Email is already registered");
        }
    }

    @Transactional
    public AuthResponse login(LoginRequest r) {
        if (r == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Login request is required");
        }
        String email = ValidationUtils.normalizeEmail(r.email());
        try {
            authManager.authenticate(new UsernamePasswordAuthenticationToken(email, r.password()));
        } catch (AuthenticationException ex) {
            log.warn("Failed login attempt for email={}", email);
            throw new ApiException(HttpStatus.UNAUTHORIZED, "Invalid email or password");
        }

        AppUser user = users.findByEmail(email)
                .orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, "Invalid email or password"));
        log.info("User logged in id={} email={}", user.getId(), user.getEmail());
        return issueSession(user);
    }

    @Transactional(noRollbackFor = ApiException.class)
    public AuthResponse refresh(RefreshTokenRequest r) {
        if (r == null || r.refreshToken() == null || r.refreshToken().isBlank()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Refresh token is required");
        }
        String tokenHash = HashUtils.sha256Hex(r.refreshToken().trim());
        RefreshToken existing = refreshTokens.findByTokenHash(tokenHash)
                .orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, "Invalid refresh token"));

        AppUser user = existing.getUser();
        if (existing.isRevoked()) {
            // Reuse of a rotated/revoked refresh token indicates compromise; revoke all sessions for safety.
            refreshTokens.revokeAllByUserId(user.getId());
            user.incrementTokenVersion();
            log.warn("Detected revoked refresh token reuse for userId={}; revoked all sessions", user.getId());
            throw new ApiException(HttpStatus.UNAUTHORIZED, "Refresh token has been revoked");
        }

        if (existing.isExpired()) {
            existing.revoke();
            throw new ApiException(HttpStatus.UNAUTHORIZED, "Refresh token has expired");
        }

        existing.revoke();
        return issueSession(user);
    }

    @Transactional
    public void logout(String authenticatedEmail, String rawRefreshToken) {
        if (rawRefreshToken != null && !rawRefreshToken.isBlank()) {
            String tokenHash = HashUtils.sha256Hex(rawRefreshToken.trim());
            refreshTokens.findByTokenHash(tokenHash).ifPresent(RefreshToken::revoke);
        }
        if (authenticatedEmail != null && !authenticatedEmail.isBlank()) {
            String normalized = ValidationUtils.normalizeEmail(authenticatedEmail);
            users.findByEmail(normalized).ifPresent(user -> {
                user.incrementTokenVersion();
                refreshTokens.revokeAllByUserId(user.getId());
                log.info("Logged out userId={} and invalidated active tokens", user.getId());
            });
        }
    }

    @Transactional
    public void forgotPassword(ForgotPasswordRequest r) {
        if (r == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Forgot password request is required");
        }
        String email = ValidationUtils.normalizeEmail(r.email());
        users.findByEmail(email).ifPresent(user -> {
            resetTokens.invalidateAllByUserId(user.getId());
            String rawToken = generateOpaqueToken();
            LocalDateTime expiresAt = LocalDateTime.now().plusMinutes(resetTokenExpirationMinutes);
            resetTokens.save(new PasswordResetToken(user, HashUtils.sha256Hex(rawToken), expiresAt));
            passwordResetNotifier.sendResetToken(user.getEmail(), rawToken, expiresAt);
        });
    }

    @Transactional
    public void resetPassword(ResetPasswordRequest r) {
        if (r == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Reset password request is required");
        }
        String tokenHash = HashUtils.sha256Hex(r.token().trim());
        PasswordResetToken resetToken = resetTokens.findByTokenHash(tokenHash)
                .orElseThrow(() -> new ApiException(HttpStatus.BAD_REQUEST, "Invalid or expired password reset token"));

        if (!resetToken.isUsable()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Invalid or expired password reset token");
        }

        AppUser user = resetToken.getUser();
        user.updatePassword(encoder.encode(r.newPassword()));
        refreshTokens.revokeAllByUserId(user.getId());
        resetToken.markUsed();
        log.info("Password reset completed for userId={}", user.getId());
    }

    @Transactional(readOnly = true)
    public UserProfileResponse getProfile(String email) {
        AppUser user = findByNormalizedEmail(email);
        return UserProfileResponse.from(user);
    }

    @Transactional
    public UserProfileResponse updateProfile(String email, UpdateProfileRequest r) {
        if (r == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Profile update request is required");
        }
        AppUser user = findByNormalizedEmail(email);
        String name = ValidationUtils.normalizeName(r.name());
        String mobileNumber = ValidationUtils.normalizeMobileNumber(r.mobileNumber());
        LocalDate birthDate = ValidationUtils.validateBirthDate(r.birthDate());

        if (users.existsByMobileNumberAndIdNot(mobileNumber, user.getId())) {
            throw new ApiException(HttpStatus.CONFLICT, "Mobile number is already registered");
        }

        user.updateProfile(name, mobileNumber, birthDate);
        return UserProfileResponse.from(user);
    }

    @Transactional
    public void changePassword(String email, ChangePasswordRequest r) {
        if (r == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Password change request is required");
        }
        AppUser user = findByNormalizedEmail(email);
        if (!encoder.matches(r.currentPassword(), user.getPassword())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Current password is incorrect");
        }
        if (encoder.matches(r.newPassword(), user.getPassword())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "New password must be different from current password");
        }
        user.updatePassword(encoder.encode(r.newPassword()));
        refreshTokens.revokeAllByUserId(user.getId());
        log.info("Password changed and sessions rotated for userId={}", user.getId());
    }

    private AuthResponse issueSession(AppUser user) {
        String accessToken = jwt.generate(user.getEmail(), user.getTokenVersion());
        String rawRefresh = generateOpaqueToken();
        LocalDateTime expiresAt = LocalDateTime.now().plusNanos(refreshExpirationMs * 1_000_000L);
        refreshTokens.save(new RefreshToken(user, HashUtils.sha256Hex(rawRefresh), expiresAt));
        return AuthResponse.of(accessToken, rawRefresh, user);
    }

    private String generateOpaqueToken() {
        byte[] bytes = new byte[32];
        SECURE_RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private AppUser findByNormalizedEmail(String email) {
        String normalized = ValidationUtils.normalizeEmail(email);
        return users.findByEmail(normalized)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "User not found"));
    }
}
