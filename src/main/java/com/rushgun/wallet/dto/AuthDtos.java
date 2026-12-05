package com.rushgun.wallet.dto;

import com.rushgun.wallet.entity.AppUser;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Past;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;
import java.time.LocalDateTime;

public class AuthDtos {

    public record RegisterRequest(
            @NotBlank(message = "Name is required")
            @Size(min = 2, max = 100, message = "Name must be between 2 and 100 characters")
            String name,

            @NotBlank(message = "Email is required")
            @Email(message = "Email must be a valid email address")
            @Size(max = 255, message = "Email must not exceed 255 characters")
            String email,

            @NotBlank(message = "Password is required")
            @Size(min = 8, max = 72, message = "Password must be between 8 and 72 characters")
            String password,

            @NotBlank(message = "Mobile number is required")
            @Pattern(
                    regexp = "^\\+?[0-9\\s-]{10,20}$",
                    message = "Mobile number must contain 10 to 15 digits (optional leading +)"
            )
            String mobileNumber,

            @NotNull(message = "Birth date is required")
            @Past(message = "Birth date must be in the past")
            LocalDate birthDate
    ) {
    }

    public record LoginRequest(
            @NotBlank(message = "Email is required")
            @Email(message = "Email must be a valid email address")
            String email,

            @NotBlank(message = "Password is required")
            String password
    ) {
    }

    public record RefreshTokenRequest(
            @NotBlank(message = "Refresh token is required")
            String refreshToken
    ) {
    }

    public record LogoutRequest(
            String refreshToken
    ) {
    }

    public record ForgotPasswordRequest(
            @NotBlank(message = "Email is required")
            @Email(message = "Email must be a valid email address")
            String email
    ) {
    }

    public record ResetPasswordRequest(
            @NotBlank(message = "Reset token is required")
            String token,

            @NotBlank(message = "New password is required")
            @Size(min = 8, max = 72, message = "New password must be between 8 and 72 characters")
            String newPassword
    ) {
    }

    public record UpdateProfileRequest(
            @NotBlank(message = "Name is required")
            @Size(min = 2, max = 100, message = "Name must be between 2 and 100 characters")
            String name,

            @NotBlank(message = "Mobile number is required")
            @Pattern(
                    regexp = "^\\+?[0-9\\s-]{10,20}$",
                    message = "Mobile number must contain 10 to 15 digits (optional leading +)"
            )
            String mobileNumber,

            @NotNull(message = "Birth date is required")
            @Past(message = "Birth date must be in the past")
            LocalDate birthDate
    ) {
    }

    public record ChangePasswordRequest(
            @NotBlank(message = "Current password is required")
            String currentPassword,

            @NotBlank(message = "New password is required")
            @Size(min = 8, max = 72, message = "New password must be between 8 and 72 characters")
            String newPassword
    ) {
    }

    public record UserProfileResponse(
            Long id,
            String name,
            String email,
            String mobileNumber,
            LocalDate birthDate,
            String role,
            LocalDateTime createdAt,
            LocalDateTime updatedAt
    ) {
        public static UserProfileResponse from(AppUser user) {
            return new UserProfileResponse(
                    user.getId(),
                    user.getName(),
                    user.getEmail(),
                    user.getMobileNumber(),
                    user.getBirthDate(),
                    user.getRole().name(),
                    user.getCreatedAt(),
                    user.getUpdatedAt()
            );
        }
    }

    public record AuthResponse(
            String token,
            String refreshToken,
            String tokenType,
            Long userId,
            String name,
            String email,
            String mobileNumber,
            LocalDate birthDate,
            String role
    ) {
        public static AuthResponse of(String token, String refreshToken, AppUser user) {
            return new AuthResponse(
                    token,
                    refreshToken,
                    "Bearer",
                    user.getId(),
                    user.getName(),
                    user.getEmail(),
                    user.getMobileNumber(),
                    user.getBirthDate(),
                    user.getRole().name()
            );
        }
    }
}
