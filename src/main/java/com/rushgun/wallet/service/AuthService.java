package com.rushgun.wallet.service;

import com.rushgun.wallet.dto.AuthDtos.AuthResponse;
import com.rushgun.wallet.dto.AuthDtos.ChangePasswordRequest;
import com.rushgun.wallet.dto.AuthDtos.LoginRequest;
import com.rushgun.wallet.dto.AuthDtos.RegisterRequest;
import com.rushgun.wallet.dto.AuthDtos.UpdateProfileRequest;
import com.rushgun.wallet.dto.AuthDtos.UserProfileResponse;
import com.rushgun.wallet.entity.AppUser;
import com.rushgun.wallet.entity.Role;
import com.rushgun.wallet.entity.Wallet;
import com.rushgun.wallet.exception.ApiException;
import com.rushgun.wallet.repository.UserRepository;
import com.rushgun.wallet.repository.WalletRepository;
import com.rushgun.wallet.security.JwtService;
import com.rushgun.wallet.util.ValidationUtils;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;

@Service
public class AuthService {

    private final UserRepository users;
    private final WalletRepository wallets;
    private final PasswordEncoder encoder;
    private final AuthenticationManager authManager;
    private final JwtService jwt;

    public AuthService(
            UserRepository users,
            WalletRepository wallets,
            PasswordEncoder encoder,
            AuthenticationManager authManager,
            JwtService jwt) {
        this.users = users;
        this.wallets = wallets;
        this.encoder = encoder;
        this.authManager = authManager;
        this.jwt = jwt;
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
            return AuthResponse.of(jwt.generate(user.getEmail()), user);
        } catch (DataIntegrityViolationException ex) {
            if (users.existsByMobileNumber(mobileNumber)) {
                throw new ApiException(HttpStatus.CONFLICT, "Mobile number is already registered");
            }
            throw new ApiException(HttpStatus.CONFLICT, "Email is already registered");
        }
    }

    @Transactional(readOnly = true)
    public AuthResponse login(LoginRequest r) {
        if (r == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Login request is required");
        }
        String email = ValidationUtils.normalizeEmail(r.email());
        try {
            authManager.authenticate(new UsernamePasswordAuthenticationToken(email, r.password()));
        } catch (AuthenticationException ex) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "Invalid email or password");
        }

        AppUser user = users.findByEmail(email)
                .orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, "Invalid email or password"));
        return AuthResponse.of(jwt.generate(user.getEmail()), user);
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
    }

    private AppUser findByNormalizedEmail(String email) {
        String normalized = ValidationUtils.normalizeEmail(email);
        return users.findByEmail(normalized)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "User not found"));
    }
}
