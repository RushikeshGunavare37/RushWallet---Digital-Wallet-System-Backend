package com.rushgun.wallet.dto;

import com.rushgun.wallet.entity.Wallet;
import com.rushgun.wallet.entity.WalletTransaction;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public class WalletDtos {

    public record AmountRequest(
            @NotNull(message = "Amount is required")
            @DecimalMin(value = "0.01", message = "Amount must be at least 0.01")
            @Digits(integer = 17, fraction = 2, message = "Amount must have at most 17 integer digits and 2 decimal places")
            BigDecimal amount,

            @Size(max = 255, message = "Description must not exceed 255 characters")
            String description
    ) {
    }

    public record TransferRequest(
            @Email(message = "Recipient email must be a valid email address")
            @Size(max = 255, message = "Recipient email must not exceed 255 characters")
            String recipientEmail,

            @Pattern(
                    regexp = "^\\+?[0-9\\s-]{10,20}$",
                    message = "Recipient mobile number must contain 10 to 15 digits (optional leading +)"
            )
            String recipientMobileNumber,

            @NotNull(message = "Amount is required")
            @DecimalMin(value = "0.01", message = "Amount must be at least 0.01")
            @Digits(integer = 17, fraction = 2, message = "Amount must have at most 17 integer digits and 2 decimal places")
            BigDecimal amount,

            @Size(max = 255, message = "Description must not exceed 255 characters")
            String description
    ) {
    }

    public record WalletResponse(
            Long walletId,
            Long userId,
            String name,
            String email,
            String mobileNumber,
            BigDecimal balance,
            String status,
            Long version,
            LocalDateTime createdAt
    ) {
        public static WalletResponse from(Wallet wallet) {
            var user = wallet.getUser();
            return new WalletResponse(
                    wallet.getId(),
                    user.getId(),
                    user.getName(),
                    user.getEmail(),
                    user.getMobileNumber(),
                    wallet.getBalance(),
                    wallet.getStatus().name(),
                    wallet.getVersion(),
                    wallet.getCreatedAt()
            );
        }
    }

    public record WalletSummaryResponse(
            Long walletId,
            String name,
            String email,
            BigDecimal balance,
            String status,
            BigDecimal totalCredited,
            BigDecimal totalDebited,
            long transactionCount
    ) {
    }

    public record RecipientLookupResponse(
            String name,
            String email,
            String mobileNumber,
            String walletStatus,
            boolean eligible,
            String message
    ) {
    }

    public record TransactionResponse(
            Long id,
            String referenceId,
            Long fromWalletId,
            Long toWalletId,
            String senderName,
            String senderEmail,
            String recipientName,
            String recipientEmail,
            BigDecimal amount,
            BigDecimal fromBalanceAfter,
            BigDecimal toBalanceAfter,
            String type,
            String status,
            String description,
            String failureReason,
            LocalDateTime createdAt,
            String idempotencyKey
    ) {
        public static TransactionResponse from(WalletTransaction t) {
            return new TransactionResponse(
                    t.getId(),
                    t.getReferenceId(),
                    t.getFromWallet() == null ? null : t.getFromWallet().getId(),
                    t.getToWallet() == null ? null : t.getToWallet().getId(),
                    t.getSenderName(),
                    t.getSenderEmail(),
                    t.getRecipientName(),
                    t.getRecipientEmail(),
                    t.getAmount(),
                    t.getFromBalanceAfter(),
                    t.getToBalanceAfter(),
                    t.getType().name(),
                    t.getStatus().name(),
                    t.getDescription(),
                    t.getFailureReason(),
                    t.getCreatedAt(),
                    t.getIdempotencyKey()
            );
        }
    }
}
