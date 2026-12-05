package com.rushgun.wallet.service;

import com.rushgun.wallet.entity.TransactionStatus;
import com.rushgun.wallet.entity.TransactionType;
import com.rushgun.wallet.entity.Wallet;
import com.rushgun.wallet.entity.WalletTransaction;
import com.rushgun.wallet.repository.WalletRepository;
import com.rushgun.wallet.repository.WalletTransactionRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.UUID;

@Service
public class TransactionAuditService {

    private static final Logger log = LoggerFactory.getLogger(TransactionAuditService.class);

    private final WalletRepository wallets;
    private final WalletTransactionRepository transactions;

    public TransactionAuditService(WalletRepository wallets, WalletTransactionRepository transactions) {
        this.wallets = wallets;
        this.transactions = transactions;
    }

    @Transactional
    public void recordFailure(
            Long fromWalletId,
            Long toWalletId,
            BigDecimal amount,
            TransactionType type,
            Long ownerUserId,
            String operation,
            String clientKey,
            String description,
            String requestHash,
            String failureReason) {
        if (fromWalletId == null && toWalletId == null) {
            return;
        }
        try {
            Wallet from = fromWalletId != null ? wallets.findWithUserById(fromWalletId).orElse(null) : null;
            Wallet to = toWalletId != null ? wallets.findWithUserById(toWalletId).orElse(null) : null;
            if (from == null && to == null) {
                return;
            }
            String auditKey = truncateKey(clientKey + ":FAILED:" + UUID.randomUUID().toString().substring(0, 8));
            WalletTransaction failed = new WalletTransaction(
                    from,
                    to,
                    amount,
                    type,
                    TransactionStatus.FAILED,
                    ownerUserId,
                    operation + "_FAILED",
                    auditKey,
                    description,
                    requestHash,
                    truncateReason(failureReason)
            );
            transactions.save(failed);
            log.warn("Recorded FAILED transaction type={} ownerUserId={} reason={}", type, ownerUserId, failureReason);
        } catch (Exception ex) {
            log.error("Failed to record audit entry for declined transaction", ex);
        }
    }

    private String truncateKey(String key) {
        return key.length() <= 255 ? key : key.substring(0, 255);
    }

    private String truncateReason(String reason) {
        if (reason == null) {
            return null;
        }
        return reason.length() <= 255 ? reason : reason.substring(0, 255);
    }
}
