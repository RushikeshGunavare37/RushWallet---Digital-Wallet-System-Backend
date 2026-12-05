package com.rushgun.wallet.service;

import com.rushgun.wallet.dto.WalletDtos.TransactionResponse;
import com.rushgun.wallet.dto.WalletDtos.TransferRequest;
import com.rushgun.wallet.entity.AppUser;
import com.rushgun.wallet.entity.TransactionType;
import com.rushgun.wallet.entity.Wallet;
import com.rushgun.wallet.entity.WalletTransaction;
import com.rushgun.wallet.exception.ApiException;
import com.rushgun.wallet.repository.UserRepository;
import com.rushgun.wallet.repository.WalletRepository;
import com.rushgun.wallet.repository.WalletTransactionRepository;
import com.rushgun.wallet.util.HashUtils;
import com.rushgun.wallet.util.ValidationUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

@Service
public class WalletTransactionExecutor {

    private static final Logger log = LoggerFactory.getLogger(WalletTransactionExecutor.class);

    private final WalletRepository wallets;
    private final UserRepository users;
    private final WalletTransactionRepository transactions;
    private final BigDecimal maxTransactionAmount;
    private final BigDecimal dailyOutgoingLimit;

    public WalletTransactionExecutor(
            WalletRepository wallets,
            UserRepository users,
            WalletTransactionRepository transactions,
            @Value("${app.wallet.max-transaction-amount:100000.00}") BigDecimal maxTransactionAmount,
            @Value("${app.wallet.daily-outgoing-limit:250000.00}") BigDecimal dailyOutgoingLimit) {
        this.wallets = wallets;
        this.users = users;
        this.transactions = transactions;
        this.maxTransactionAmount = maxTransactionAmount;
        this.dailyOutgoingLimit = dailyOutgoingLimit;
    }

    @Transactional
    public TransactionResponse executeAdd(String email, BigDecimal amount, String key, String description) {
        validateKey(key);
        validateAmount(amount);

        String trimmedKey = key.trim();
        String normalizedDesc = normalizeDescription(description);
        String requestHash = computeRequestHash("ADD", amount, null, normalizedDesc);

        AppUser user = findUserByEmail(email, "User not found");
        Wallet wallet = wallets.findByUserIdForUpdate(user.getId())
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Wallet not found"));

        var prior = transactions.findByOwnerUserIdAndOperationAndIdempotencyKey(user.getId(), "ADD", trimmedKey);
        if (prior.isPresent()) {
            WalletTransaction existing = prior.get();
            validateIdempotentReplay(existing, requestHash, null, amount);
            return TransactionResponse.from(existing);
        }

        if (wallet.isFrozen()) {
            throw fail(HttpStatus.FORBIDDEN, "Wallet is frozen",
                    null, wallet.getId(), amount, TransactionType.ADD, user.getId(), "ADD", trimmedKey, normalizedDesc, requestHash);
        }
        if (amount.compareTo(maxTransactionAmount) > 0) {
            throw fail(HttpStatus.BAD_REQUEST, "Amount exceeds single transaction limit of " + maxTransactionAmount,
                    null, wallet.getId(), amount, TransactionType.ADD, user.getId(), "ADD", trimmedKey, normalizedDesc, requestHash);
        }

        wallet.credit(amount);
        WalletTransaction saved = transactions.save(
                new WalletTransaction(null, wallet, amount, TransactionType.ADD, user.getId(), "ADD", trimmedKey, normalizedDesc, requestHash)
        );
        log.info("Credited walletId={} userId={} amount={} ref={}", wallet.getId(), user.getId(), amount, saved.getReferenceId());
        return TransactionResponse.from(saved);
    }

    @Transactional
    public TransactionResponse executeWithdraw(String email, BigDecimal amount, String key, String description) {
        validateKey(key);
        validateAmount(amount);

        String trimmedKey = key.trim();
        String normalizedDesc = normalizeDescription(description);
        String requestHash = computeRequestHash("WITHDRAW", amount, null, normalizedDesc);

        AppUser user = findUserByEmail(email, "User not found");
        Wallet wallet = wallets.findByUserIdForUpdate(user.getId())
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Wallet not found"));

        var prior = transactions.findByOwnerUserIdAndOperationAndIdempotencyKey(user.getId(), "WITHDRAW", trimmedKey);
        if (prior.isPresent()) {
            WalletTransaction existing = prior.get();
            validateIdempotentReplay(existing, requestHash, null, amount);
            return TransactionResponse.from(existing);
        }

        if (wallet.isFrozen()) {
            throw fail(HttpStatus.FORBIDDEN, "Wallet is frozen",
                    wallet.getId(), null, amount, TransactionType.WITHDRAW, user.getId(), "WITHDRAW", trimmedKey, normalizedDesc, requestHash);
        }
        if (amount.compareTo(maxTransactionAmount) > 0) {
            throw fail(HttpStatus.BAD_REQUEST, "Amount exceeds single transaction limit of " + maxTransactionAmount,
                    wallet.getId(), null, amount, TransactionType.WITHDRAW, user.getId(), "WITHDRAW", trimmedKey, normalizedDesc, requestHash);
        }
        if (exceedsDailyOutgoingLimit(user.getId(), amount)) {
            throw fail(HttpStatus.BAD_REQUEST, "Daily outgoing limit of " + dailyOutgoingLimit + " exceeded",
                    wallet.getId(), null, amount, TransactionType.WITHDRAW, user.getId(), "WITHDRAW", trimmedKey, normalizedDesc, requestHash);
        }
        if (wallet.getBalance().compareTo(amount) < 0) {
            throw fail(HttpStatus.BAD_REQUEST, "Insufficient wallet balance",
                    wallet.getId(), null, amount, TransactionType.WITHDRAW, user.getId(), "WITHDRAW", trimmedKey, normalizedDesc, requestHash);
        }

        wallet.debit(amount);
        WalletTransaction saved = transactions.save(
                new WalletTransaction(wallet, null, amount, TransactionType.WITHDRAW, user.getId(), "WITHDRAW", trimmedKey, normalizedDesc, requestHash)
        );
        log.info("Debited walletId={} userId={} amount={} ref={}", wallet.getId(), user.getId(), amount, saved.getReferenceId());
        return TransactionResponse.from(saved);
    }

    @Transactional
    public TransactionResponse executeTransfer(String email, TransferRequest request, String key) {
        if (request == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Transfer request is required");
        }
        validateKey(key);
        validateAmount(request.amount());

        String trimmedKey = key.trim();
        String normalizedDesc = normalizeDescription(request.description());
        String senderEmail = ValidationUtils.normalizeEmail(email);
        AppUser sender = findUserByEmail(senderEmail, "Sender not found");
        AppUser recipient = resolveRecipient(request.recipientEmail(), request.recipientMobileNumber());

        if (sender.getId().equals(recipient.getId())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Cannot transfer to yourself");
        }

        Long senderWalletId = wallets.findWalletIdByUserId(sender.getId())
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Sender wallet not found"));
        Long recipientWalletId = wallets.findWalletIdByUserId(recipient.getId())
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Recipient wallet not found"));

        Long firstId = Math.min(senderWalletId, recipientWalletId);
        Long secondId = Math.max(senderWalletId, recipientWalletId);

        List<Wallet> locked = wallets.lockWallets(List.of(firstId, secondId));
        if (locked.size() != 2) {
            throw new ApiException(HttpStatus.NOT_FOUND, "One or both wallets could not be locked");
        }

        Map<Long, Wallet> byId = new HashMap<>();
        for (Wallet w : locked) {
            byId.put(w.getId(), w);
        }

        Wallet from = byId.get(senderWalletId);
        Wallet to = byId.get(recipientWalletId);
        if (from == null || to == null) {
            throw new ApiException(HttpStatus.NOT_FOUND, "Wallet not found");
        }

        String requestHash = computeRequestHash("TRANSFER", request.amount(), to.getId(), normalizedDesc);

        var prior = transactions.findByOwnerUserIdAndOperationAndIdempotencyKey(sender.getId(), "TRANSFER", trimmedKey);
        if (prior.isPresent()) {
            WalletTransaction existing = prior.get();
            validateIdempotentReplay(existing, requestHash, to.getId(), request.amount());
            return TransactionResponse.from(existing);
        }

        if (from.isFrozen()) {
            throw fail(HttpStatus.FORBIDDEN, "Sender wallet is frozen",
                    from.getId(), to.getId(), request.amount(), TransactionType.TRANSFER, sender.getId(), "TRANSFER", trimmedKey, normalizedDesc, requestHash);
        }
        if (to.isFrozen()) {
            throw fail(HttpStatus.FORBIDDEN, "Recipient wallet is frozen",
                    from.getId(), to.getId(), request.amount(), TransactionType.TRANSFER, sender.getId(), "TRANSFER", trimmedKey, normalizedDesc, requestHash);
        }
        if (request.amount().compareTo(maxTransactionAmount) > 0) {
            throw fail(HttpStatus.BAD_REQUEST, "Amount exceeds single transaction limit of " + maxTransactionAmount,
                    from.getId(), to.getId(), request.amount(), TransactionType.TRANSFER, sender.getId(), "TRANSFER", trimmedKey, normalizedDesc, requestHash);
        }
        if (exceedsDailyOutgoingLimit(sender.getId(), request.amount())) {
            throw fail(HttpStatus.BAD_REQUEST, "Daily outgoing limit of " + dailyOutgoingLimit + " exceeded",
                    from.getId(), to.getId(), request.amount(), TransactionType.TRANSFER, sender.getId(), "TRANSFER", trimmedKey, normalizedDesc, requestHash);
        }
        if (from.getBalance().compareTo(request.amount()) < 0) {
            throw fail(HttpStatus.BAD_REQUEST, "Insufficient wallet balance",
                    from.getId(), to.getId(), request.amount(), TransactionType.TRANSFER, sender.getId(), "TRANSFER", trimmedKey, normalizedDesc, requestHash);
        }

        from.debit(request.amount());
        to.credit(request.amount());

        WalletTransaction saved = transactions.save(
                new WalletTransaction(
                        from,
                        to,
                        request.amount(),
                        TransactionType.TRANSFER,
                        sender.getId(),
                        "TRANSFER",
                        trimmedKey,
                        normalizedDesc,
                        requestHash
                )
        );
        log.info("Transferred fromWallet={} toWallet={} amount={} ref={}",
                from.getId(), to.getId(), request.amount(), saved.getReferenceId());
        return TransactionResponse.from(saved);
    }

    private WalletOperationException fail(
            HttpStatus status,
            String message,
            Long fromWalletId,
            Long toWalletId,
            BigDecimal amount,
            TransactionType type,
            Long ownerUserId,
            String operation,
            String key,
            String description,
            String requestHash) {
        return new WalletOperationException(
                status,
                message,
                fromWalletId,
                toWalletId,
                amount,
                type,
                ownerUserId,
                operation,
                key,
                description,
                requestHash
        );
    }

    private boolean exceedsDailyOutgoingLimit(Long userId, BigDecimal amount) {
        if (dailyOutgoingLimit == null || dailyOutgoingLimit.compareTo(BigDecimal.ZERO) <= 0) {
            return false;
        }
        BigDecimal outgoingToday = transactions.sumOutgoingSinceByUserId(userId, LocalDate.now().atStartOfDay());
        return outgoingToday.add(amount).compareTo(dailyOutgoingLimit) > 0;
    }

    private AppUser resolveRecipient(String recipientEmail, String recipientMobileNumber) {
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

    private AppUser findUserByEmail(String email, String notFoundMessage) {
        String normalized = ValidationUtils.normalizeEmail(email);
        return users.findByEmail(normalized)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, notFoundMessage));
    }

    private void validateKey(String key) {
        if (key == null || key.isBlank() || key.length() > 100) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "A valid Idempotency-Key header is required");
        }
    }

    private void validateAmount(BigDecimal amount) {
        if (amount == null || amount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Amount must be greater than zero");
        }
    }

    private String normalizeDescription(String description) {
        return (description == null || description.isBlank()) ? null : description.trim();
    }

    private String computeRequestHash(String operation, BigDecimal amount, Long toWalletId, String description) {
        String canonical = operation
                + "|" + amount.setScale(2, RoundingMode.HALF_UP).toPlainString()
                + "|" + (toWalletId == null ? "" : toWalletId)
                + "|" + (description == null ? "" : description);
        return HashUtils.sha256Hex(canonical);
    }

    private void validateIdempotentReplay(
            WalletTransaction existing,
            String requestHash,
            Long expectedToWalletId,
            BigDecimal amount) {
        if (existing.getAmount().compareTo(amount) != 0) {
            throw new ApiException(HttpStatus.CONFLICT, "Idempotency-Key already used with a different amount");
        }
        if (expectedToWalletId != null) {
            Long existingToId = existing.getToWallet() == null ? null : existing.getToWallet().getId();
            if (!Objects.equals(existingToId, expectedToWalletId)) {
                throw new ApiException(HttpStatus.CONFLICT, "Idempotency-Key already used with a different recipient");
            }
        }
        if (existing.getRequestHash() != null && !existing.getRequestHash().equals(requestHash)) {
            throw new ApiException(HttpStatus.CONFLICT, "Idempotency-Key already used with different request parameters");
        }
    }
}
