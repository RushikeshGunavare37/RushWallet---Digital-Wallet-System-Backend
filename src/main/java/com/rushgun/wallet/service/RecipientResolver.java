package com.rushgun.wallet.service;

import com.rushgun.wallet.entity.AppUser;
import com.rushgun.wallet.exception.ApiException;
import com.rushgun.wallet.repository.UserRepository;
import com.rushgun.wallet.util.ValidationUtils;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import java.util.Objects;

@Component
public class RecipientResolver {

    private final UserRepository users;

    public RecipientResolver(UserRepository users) {
        this.users = users;
    }

    public AppUser findUserByEmail(String email, String notFoundMessage) {
        String normalized = ValidationUtils.normalizeEmail(email);
        return users.findByEmail(normalized)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, notFoundMessage));
    }

    public AppUser resolveRecipient(String recipientEmail, String recipientMobileNumber) {
        boolean hasEmail = recipientEmail != null && !recipientEmail.isBlank();
        boolean hasMobile = recipientMobileNumber != null && !recipientMobileNumber.isBlank();

        if (!hasEmail && !hasMobile) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Recipient email or mobile number is required");
        }

        if (hasEmail && hasMobile) {
            AppUser byEmail = findUserByEmail(recipientEmail, "Recipient not found");
            String normalizedMobile = ValidationUtils.normalizeMobileNumber(recipientMobileNumber);
            if (!Objects.equals(byEmail.getMobileNumber(), normalizedMobile)) {
                throw new ApiException(
                        HttpStatus.BAD_REQUEST,
                        "Recipient email and mobile number do not match the same user"
                );
            }
            return byEmail;
        }

        if (hasEmail) {
            return findUserByEmail(recipientEmail, "Recipient not found");
        }

        String normalizedMobile = ValidationUtils.normalizeMobileNumber(recipientMobileNumber);
        return users.findByMobileNumber(normalizedMobile)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Recipient not found"));
    }
}
