package com.rushgun.wallet.controller;

import com.rushgun.wallet.dto.AuthDtos.AuthResponse;
import com.rushgun.wallet.dto.AuthDtos.ForgotPasswordRequest;
import com.rushgun.wallet.dto.AuthDtos.LoginRequest;
import com.rushgun.wallet.dto.AuthDtos.LogoutRequest;
import com.rushgun.wallet.dto.AuthDtos.RefreshTokenRequest;
import com.rushgun.wallet.dto.AuthDtos.RegisterRequest;
import com.rushgun.wallet.dto.AuthDtos.ResetPasswordRequest;
import com.rushgun.wallet.service.AuthService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/auth")
public class AuthController {

    private final AuthService service;

    public AuthController(AuthService service) {
        this.service = service;
    }

    @PostMapping("/register")
    public ResponseEntity<AuthResponse> register(@Valid @RequestBody RegisterRequest request) {
        AuthResponse response = service.register(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @PostMapping("/login")
    public ResponseEntity<AuthResponse> login(@Valid @RequestBody LoginRequest request) {
        return ResponseEntity.ok(service.login(request));
    }

    @PostMapping("/refresh")
    public ResponseEntity<AuthResponse> refresh(@Valid @RequestBody RefreshTokenRequest request) {
        return ResponseEntity.ok(service.refresh(request));
    }

    @PostMapping("/logout")
    public ResponseEntity<Map<String, String>> logout(
            Authentication authentication,
            @RequestBody(required = false) LogoutRequest request) {
        String email = (authentication != null && authentication.isAuthenticated())
                ? authentication.getName()
                : null;
        String refreshToken = request != null ? request.refreshToken() : null;
        service.logout(email, refreshToken);
        return ResponseEntity.ok(Map.of("message", "Logged out successfully"));
    }

    @PostMapping("/forgot-password")
    public ResponseEntity<Map<String, String>> forgotPassword(@Valid @RequestBody ForgotPasswordRequest request) {
        service.forgotPassword(request);
        return ResponseEntity.ok(Map.of(
                "message", "If an account exists for that email, password reset instructions have been issued"
        ));
    }

    @PostMapping("/reset-password")
    public ResponseEntity<Map<String, String>> resetPassword(@Valid @RequestBody ResetPasswordRequest request) {
        service.resetPassword(request);
        return ResponseEntity.ok(Map.of("message", "Password has been reset successfully"));
    }
}
