package com.rushgun.wallet.service;

import com.rushgun.wallet.dto.WalletDtos.TransactionResponse;
import com.rushgun.wallet.dto.WalletDtos.TransferRequest;
import com.rushgun.wallet.dto.WalletDtos.WalletResponse;
import com.rushgun.wallet.dto.WalletDtos.WalletSummaryResponse;
import com.rushgun.wallet.entity.AppUser;
import com.rushgun.wallet.entity.TransactionType;
import com.rushgun.wallet.entity.Wallet;
import com.rushgun.wallet.entity.WalletTransaction;
import com.rushgun.wallet.exception.ApiException;
import com.rushgun.wallet.repository.UserRepository;
import com.rushgun.wallet.repository.WalletRepository;
import com.rushgun.wallet.repository.WalletTransactionRepository;
import com.rushgun.wallet.util.ValidationUtils;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

@Service
public class WalletService {

    private final WalletRepository wallets;
    private final UserRepository users;
    private final WalletTransactionRepository transactions;

    public WalletService(
            WalletRepository wallets,
            UserRepository users,
            WalletTransactionRepository transactions) {
        this.wallets = wallets;
        this.users = users;
        this.transactions = transactions;
    }

    @Transactional(readOnly = true)
    public WalletResponse getWallet(String email) {
        Wallet wallet = ownedWallet(email);
        return WalletResponse.from(wallet);
    }

    @Transactional(readOnly = true)
    public WalletSummaryResponse getSummary(String email) {
        AppUser user = findUserByEmail(email, "User not found");
        Wallet wallet = findWalletByUserId(user.getId(), "Wallet not found");

        BigDecimal totalCredited = transactions.sumIncomingByUserId(user.getId());
        BigDecimal totalDebited = transactions.sumOutgoingByUserId(user.getId());
        long count = transactions.countTransactionsForUser(user.getId());

        return new WalletSummaryResponse(
                wallet.getId(),
                user.getName(),
                user.getEmail(),
                wallet.getBalance(),
                wallet.getStatus().name(),
                totalCredited,
                totalDebited,
                count
        );
    }

    @Transactional
    public TransactionResponse add(String email, BigDecimal amount, String key, String description) {
        validateKey(key);
        validateAmount(amount);

        AppUser user = findUserByEmail(email, "User not found");
        Wallet wallet = wallets.findByUserIdForUpdate(user.getId())
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Wallet not found"));

        var prior = transactions.findByOwnerUserIdAndOperationAndIdempotencyKey(user.getId(), "ADD", key.trim());
        if (prior.isPresent()) {
            WalletTransaction existing = prior.get();
            validateIdempotentAmount(existing, amount);
            return TransactionResponse.from(existing);
        }

        ensureWalletActive(wallet, "Wallet is frozen");
        wallet.credit(amount);

        WalletTransaction saved = transactions.save(
                new WalletTransaction(null, wallet, amount, TransactionType.ADD, user.getId(), "ADD", key, description)
        );
        return TransactionResponse.from(saved);
    }

    @Transactional
    public TransactionResponse withdraw(String email, BigDecimal amount, String key, String description) {
        validateKey(key);
        validateAmount(amount);

        AppUser user = findUserByEmail(email, "User not found");
        Wallet wallet = wallets.findByUserIdForUpdate(user.getId())
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Wallet not found"));

        var prior = transactions.findByOwnerUserIdAndOperationAndIdempotencyKey(user.getId(), "WITHDRAW", key.trim());
        if (prior.isPresent()) {
            WalletTransaction existing = prior.get();
            validateIdempotentAmount(existing, amount);
            return TransactionResponse.from(existing);
        }

        ensureWalletActive(wallet, "Wallet is frozen");
        if (wallet.getBalance().compareTo(amount) < 0) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Insufficient wallet balance");
        }

        wallet.debit(amount);
        WalletTransaction saved = transactions.save(
                new WalletTransaction(wallet, null, amount, TransactionType.WITHDRAW, user.getId(), "WITHDRAW", key, description)
        );
        return TransactionResponse.from(saved);
    }

    @Transactional
    public TransactionResponse transfer(String email, TransferRequest request, String key) {
        if (request == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Transfer request is required");
        }
        validateKey(key);
        validateAmount(request.amount());

        String senderEmail = ValidationUtils.normalizeEmail(email);
        AppUser sender = findUserByEmail(senderEmail, "Sender not found");
        AppUser recipient = resolveRecipient(request.recipientEmail(), request.recipientMobileNumber());

        if (sender.getId().equals(recipient.getId())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Cannot transfer to yourself");
        }

        Wallet senderRef = findWalletByUserId(sender.getId(), "Sender wallet not found");
        Wallet recipientRef = findWalletByUserId(recipient.getId(), "Recipient wallet not found");

        Long firstId = Math.min(senderRef.getId(), recipientRef.getId());
        Long secondId = Math.max(senderRef.getId(), recipientRef.getId());

        List<Wallet> locked = wallets.lockWallets(List.of(firstId, secondId));
        if (locked.size() != 2) {
            throw new ApiException(HttpStatus.NOT_FOUND, "One or both wallets could not be locked");
        }

        Map<Long, Wallet> byId = new HashMap<>();
        for (Wallet w : locked) {
            byId.put(w.getId(), w);
        }

        Wallet from = byId.get(senderRef.getId());
        Wallet to = byId.get(recipientRef.getId());
        if (from == null || to == null) {
            throw new ApiException(HttpStatus.NOT_FOUND, "Wallet not found");
        }

        var prior = transactions.findByOwnerUserIdAndOperationAndIdempotencyKey(sender.getId(), "TRANSFER", key.trim());
        if (prior.isPresent()) {
            WalletTransaction existing = prior.get();
            validateIdempotentTransfer(existing, to.getId(), request.amount());
            return TransactionResponse.from(existing);
        }

        ensureWalletActive(from, "Sender wallet is frozen");
        ensureWalletActive(to, "Recipient wallet is frozen");

        if (from.getBalance().compareTo(request.amount()) < 0) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Insufficient wallet balance");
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
                        key,
                        request.description()
                )
        );
        return TransactionResponse.from(saved);
    }

    @Transactional(readOnly = true)
    public Page<TransactionResponse> history(
            String email,
            int page,
            int size,
            TransactionType type,
            String direction,
            LocalDateTime fromDate,
            LocalDateTime toDate) {
        Pageable pageable = ValidationUtils.createPageable(
                page,
                size,
                Sort.by(Sort.Direction.DESC, "createdAt", "id")
        );

        String normalizedDirection = normalizeDirection(direction);
        if (fromDate != null && toDate != null && fromDate.isAfter(toDate)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "'from' timestamp must not be after 'to' timestamp");
        }

        AppUser user = findUserByEmail(email, "User not found");
        return transactions.findHistoryForUser(user.getId(), normalizedDirection, type, fromDate, toDate, pageable)
                .map(TransactionResponse::from);
    }

    @Transactional(readOnly = true)
    public TransactionResponse getTransaction(String email, Long transactionId) {
        AppUser user = findUserByEmail(email, "User not found");
        WalletTransaction tx = transactions.findWithWalletsById(transactionId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Transaction not found"));

        boolean isSender = tx.getFromWallet() != null && Objects.equals(tx.getFromWallet().getUser().getId(), user.getId());
        boolean isRecipient = tx.getToWallet() != null && Objects.equals(tx.getToWallet().getUser().getId(), user.getId());
        if (!isSender && !isRecipient) {
            throw new ApiException(HttpStatus.FORBIDDEN, "Access denied to this transaction");
        }
        return TransactionResponse.from(tx);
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

    private Wallet findWalletByUserId(Long userId, String notFoundMessage) {
        return wallets.findByUserId(userId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, notFoundMessage));
    }

    private Wallet ownedWallet(String email) {
        AppUser user = findUserByEmail(email, "User not found");
        return findWalletByUserId(user.getId(), "Wallet not found");
    }

    private void ensureWalletActive(Wallet wallet, String message) {
        if (wallet.isFrozen()) {
            throw new ApiException(HttpStatus.FORBIDDEN, message);
        }
    }

    private String normalizeDirection(String direction) {
        if (direction == null || direction.isBlank()) {
            return "ALL";
        }
        String normalized = direction.trim().toUpperCase(Locale.ROOT);
        if (!normalized.equals("ALL") && !normalized.equals("INCOMING") && !normalized.equals("OUTGOING")) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Direction must be ALL, INCOMING, or OUTGOING");
        }
        return normalized;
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

    private void validateIdempotentAmount(WalletTransaction existing, BigDecimal amount) {
        if (existing.getAmount().compareTo(amount) != 0) {
            throw new ApiException(HttpStatus.CONFLICT, "Idempotency-Key already used with a different amount");
        }
    }

    private void validateIdempotentTransfer(WalletTransaction existing, Long expectedToWalletId, BigDecimal amount) {
        validateIdempotentAmount(existing, amount);
        Long existingToId = existing.getToWallet() == null ? null : existing.getToWallet().getId();
        if (!Objects.equals(existingToId, expectedToWalletId)) {
            throw new ApiException(HttpStatus.CONFLICT, "Idempotency-Key already used with a different recipient");
        }
    }
}
