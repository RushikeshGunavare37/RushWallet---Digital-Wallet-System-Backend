package com.rushgun.wallet.util;

import com.rushgun.wallet.exception.ApiException;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;

import java.time.LocalDate;
import java.util.Locale;
import java.util.regex.Pattern;

public final class ValidationUtils {

    public static final int MAX_PAGE_SIZE = 100;
    private static final Pattern NORMALIZED_MOBILE_PATTERN = Pattern.compile("^\\+?[0-9]{10,15}$");
    private static final LocalDate MIN_BIRTH_DATE = LocalDate.of(1900, 1, 1);

    private ValidationUtils() {
    }

    public static String normalizeName(String name) {
        if (name == null || name.isBlank()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Name is required");
        }
        String trimmed = name.trim();
        if (trimmed.length() < 2 || trimmed.length() > 100) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Name must be between 2 and 100 characters");
        }
        return trimmed;
    }

    public static String normalizeEmail(String email) {
        if (email == null || email.isBlank()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Email is required");
        }
        return email.trim().toLowerCase(Locale.ROOT);
    }

    public static String normalizeMobileNumber(String mobileNumber) {
        if (mobileNumber == null || mobileNumber.isBlank()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Mobile number is required");
        }
        String normalized = mobileNumber.trim().replaceAll("[\\s-]+", "");
        if (!NORMALIZED_MOBILE_PATTERN.matcher(normalized).matches()) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "Mobile number must contain 10 to 15 digits (optional leading +)"
            );
        }
        return normalized;
    }

    public static LocalDate validateBirthDate(LocalDate birthDate) {
        if (birthDate == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Birth date is required");
        }
        if (!birthDate.isBefore(LocalDate.now())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Birth date must be in the past");
        }
        if (birthDate.isBefore(MIN_BIRTH_DATE)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Birth date must not be before 1900-01-01");
        }
        return birthDate;
    }

    public static Pageable createPageable(int page, int size, Sort sort) {
        if (page < 0) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Page index must be zero or greater");
        }
        if (size <= 0 || size > MAX_PAGE_SIZE) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Page size must be between 1 and " + MAX_PAGE_SIZE);
        }
        return PageRequest.of(page, size, sort);
    }
}
