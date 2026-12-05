package com.rushgun.wallet.service;

import com.rushgun.wallet.dto.WalletDtos.RecipientLookupResponse;
import com.rushgun.wallet.dto.WalletDtos.TransactionResponse;
import com.rushgun.wallet.dto.WalletDtos.TransferRequest;
import com.rushgun.wallet.dto.WalletDtos.WalletResponse;
import com.rushgun.wallet.dto.WalletDtos.WalletSummaryResponse;
import com.rushgun.wallet.entity.AppUser;
import com.rushgun.wallet.entity.TransactionType;
import com.rushgun.wallet.entity.Wallet;
import com.rushgun.wallet.entity.WalletTransaction;
import com.rushgun.wallet.exception.ApiException;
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
import java.util.Locale;
import java.util.Objects;

@Service
public class WalletService {

    private final WalletRepository wallets;
    private final RecipientResolver recipientResolver;
    private final WalletTransactionRepository transactions;
    private final WalletTransactionExecutor executor;
    private final TransactionAuditService auditService;

    public WalletService(
            WalletRepository wallets,
            RecipientResolver recipientResolver,
            WalletTransactionRepository transactions,
            WalletTransactionExecutor executor,
            TransactionAuditService auditService) {
        this.wallets = wallets;
        this.recipientResolver = recipientResolver;
        this.transactions = transactions;
        this.executor = executor;
        this.auditService = auditService;
    }

    @Transactional(readOnly = true)
    public RecipientLookupResponse lookupRecipient(
            String senderEmail,
            String recipientEmail,
            String recipientMobileNumber) {
        AppUser sender = findUserByEmail(senderEmail, "User not found");
        AppUser recipient = recipientResolver.resolveRecipient(recipientEmail, recipientMobileNumber);

        if (sender.getId().equals(recipient.getId())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Cannot transfer to yourself");
        }

        Wallet recipientWallet = findWalletByUserId(recipient.getId(), "Recipient wallet not found");
        boolean frozen = recipientWallet.isFrozen();
        return new RecipientLookupResponse(
                recipient.getName(),
                recipient.getEmail(),
                recipient.getMobileNumber(),
                recipientWallet.getStatus().name(),
                !frozen,
                frozen ? "Recipient wallet is frozen" : "Recipient verified"
        );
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

    public TransactionResponse add(String email, BigDecimal amount, String key, String description) {
        try {
            return executor.executeAdd(email, amount, key, description);
        } catch (WalletOperationException ex) {
            recordFailure(ex);
            throw ex;
        }
    }

    public TransactionResponse withdraw(String email, BigDecimal amount, String key, String description) {
        try {
            return executor.executeWithdraw(email, amount, key, description);
        } catch (WalletOperationException ex) {
            recordFailure(ex);
            throw ex;
        }
    }

    public TransactionResponse transfer(String email, TransferRequest request, String key) {
        try {
            return executor.executeTransfer(email, request, key);
        } catch (WalletOperationException ex) {
            recordFailure(ex);
            throw ex;
        }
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

    private void recordFailure(WalletOperationException ex) {
        auditService.recordFailure(
                ex.getFromWalletId(),
                ex.getToWalletId(),
                ex.getAmount(),
                ex.getType(),
                ex.getOwnerUserId(),
                ex.getOperation(),
                ex.getKey(),
                ex.getDescription(),
                ex.getRequestHash(),
                ex.getMessage()
        );
    }

    private AppUser findUserByEmail(String email, String notFoundMessage) {
        return recipientResolver.findUserByEmail(email, notFoundMessage);
    }

    private Wallet findWalletByUserId(Long userId, String notFoundMessage) {
        return wallets.findByUserId(userId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, notFoundMessage));
    }

    private Wallet ownedWallet(String email) {
        AppUser user = findUserByEmail(email, "User not found");
        return findWalletByUserId(user.getId(), "Wallet not found");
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
}
