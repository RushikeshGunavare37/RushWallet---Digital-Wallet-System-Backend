package com.rushgun.wallet.service;

import com.rushgun.wallet.entity.TransactionType;
import com.rushgun.wallet.exception.ApiException;
import org.springframework.http.HttpStatus;

import java.math.BigDecimal;

public class WalletOperationException extends ApiException {

    private final Long fromWalletId;
    private final Long toWalletId;
    private final BigDecimal amount;
    private final TransactionType type;
    private final Long ownerUserId;
    private final String operation;
    private final String key;
    private final String description;
    private final String requestHash;

    public WalletOperationException(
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
        super(status, message);
        this.fromWalletId = fromWalletId;
        this.toWalletId = toWalletId;
        this.amount = amount;
        this.type = type;
        this.ownerUserId = ownerUserId;
        this.operation = operation;
        this.key = key;
        this.description = description;
        this.requestHash = requestHash;
    }

    public Long getFromWalletId() {
        return fromWalletId;
    }

    public Long getToWalletId() {
        return toWalletId;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public TransactionType getType() {
        return type;
    }

    public Long getOwnerUserId() {
        return ownerUserId;
    }

    public String getOperation() {
        return operation;
    }

    public String getKey() {
        return key;
    }

    public String getDescription() {
        return description;
    }

    public String getRequestHash() {
        return requestHash;
    }
}
