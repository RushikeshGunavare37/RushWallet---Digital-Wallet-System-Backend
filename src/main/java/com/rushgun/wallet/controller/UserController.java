package com.rushgun.wallet.controller;

import com.rushgun.wallet.dto.AuthDtos.ChangePasswordRequest;
import com.rushgun.wallet.dto.AuthDtos.UpdateProfileRequest;
import com.rushgun.wallet.dto.AuthDtos.UserProfileResponse;
import com.rushgun.wallet.security.SecurityUtils;
import com.rushgun.wallet.service.AuthService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/user")
public class UserController {

    private final AuthService authService;

    public UserController(AuthService authService) {
        this.authService = authService;
    }

    @GetMapping("/me")
    public ResponseEntity<UserProfileResponse> getProfile(Authentication authentication) {
        String email = SecurityUtils.extractEmail(authentication);
        return ResponseEntity.ok(authService.getProfile(email));
    }

    @PutMapping("/me")
    public ResponseEntity<UserProfileResponse> updateProfile(
            Authentication authentication,
            @Valid @RequestBody UpdateProfileRequest request) {
        String email = SecurityUtils.extractEmail(authentication);
        return ResponseEntity.ok(authService.updateProfile(email, request));
    }

    @PutMapping("/password")
    public ResponseEntity<Map<String, String>> changePassword(
            Authentication authentication,
            @Valid @RequestBody ChangePasswordRequest request) {
        String email = SecurityUtils.extractEmail(authentication);
        authService.changePassword(email, request);
        return ResponseEntity.ok(Map.of("message", "Password updated successfully"));
    }
}
