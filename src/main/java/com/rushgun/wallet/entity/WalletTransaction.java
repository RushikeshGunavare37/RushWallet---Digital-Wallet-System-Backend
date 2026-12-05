package com.rushgun.wallet.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.Objects;
import java.util.UUID;

@Entity
@Table(
        name = "wallet_transactions",
        uniqueConstraints = {
                @UniqueConstraint(
                        name = "uk_idempotency_operation",
                        columnNames = {"owner_user_id", "operation", "idempotency_key"}
                ),
                @UniqueConstraint(
                        name = "uk_transaction_reference",
                        columnNames = "reference_id"
                )
        },
        indexes = {
                @Index(name = "idx_tx_created_at", columnList = "created_at"),
                @Index(name = "idx_tx_owner_created", columnList = "owner_user_id, created_at")
        }
)
public class WalletTransaction {

    private static final int CURRENCY_SCALE = 2;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "reference_id", unique = true, length = 36)
    private String referenceId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "from_wallet_id")
    private Wallet fromWallet;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "to_wallet_id")
    private Wallet toWallet;

    @Column(name = "sender_name", length = 100)
    private String senderName;

    @Column(name = "sender_email", length = 255)
    private String senderEmail;

    @Column(name = "recipient_name", length = 100)
    private String recipientName;

    @Column(name = "recipient_email", length = 255)
    private String recipientEmail;

    @Column(nullable = false, precision = 19, scale = 2)
    private BigDecimal amount;

    @Column(name = "from_balance_after", precision = 19, scale = 2)
    private BigDecimal fromBalanceAfter;

    @Column(name = "to_balance_after", precision = 19, scale = 2)
    private BigDecimal toBalanceAfter;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private TransactionType type;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private TransactionStatus status;

    @Column(length = 255)
    private String description;

    @Column(name = "request_hash", length = 64)
    private String requestHash;

    @Column(name = "failure_reason", length = 255)
    private String failureReason;

    @Column(name = "owner_user_id", nullable = false)
    private Long ownerUserId;

    @Column(nullable = false)
    private String operation;

    @Column(name = "idempotency_key", nullable = false)
    private String idempotencyKey;

    @Column(nullable = false)
    private LocalDateTime createdAt;

    protected WalletTransaction() {
    }

    public WalletTransaction(
            Wallet from,
            Wallet to,
            BigDecimal amount,
            TransactionType type,
            Long owner,
            String operation,
            String key,
            String description,
            String requestHash) {
        this(from, to, amount, type, TransactionStatus.SUCCESS, owner, operation, key, description, requestHash, null);
    }

    public WalletTransaction(
            Wallet from,
            Wallet to,
            BigDecimal amount,
            TransactionType type,
            TransactionStatus status,
            Long owner,
            String operation,
            String key,
            String description,
            String requestHash,
            String failureReason) {
        if (from == null && to == null) {
            throw new IllegalArgumentException("At least one of fromWallet or toWallet must be provided");
        }
        if (amount == null || amount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("Transaction amount must be greater than zero");
        }
        if (operation == null || operation.isBlank()) {
            throw new IllegalArgumentException("Operation must not be blank");
        }
        if (key == null || key.isBlank()) {
            throw new IllegalArgumentException("Idempotency key must not be blank");
        }

        this.referenceId = UUID.randomUUID().toString();
        this.fromWallet = from;
        this.toWallet = to;
        if (from != null) {
            AppUser sender = from.getUser();
            this.senderName = sender != null ? sender.getName() : null;
            this.senderEmail = sender != null ? sender.getEmail() : null;
            this.fromBalanceAfter = from.getBalance();
        }
        if (to != null) {
            AppUser recipient = to.getUser();
            this.recipientName = recipient != null ? recipient.getName() : null;
            this.recipientEmail = recipient != null ? recipient.getEmail() : null;
            this.toBalanceAfter = to.getBalance();
        }
        this.amount = amount.setScale(CURRENCY_SCALE, RoundingMode.HALF_UP);
        this.type = Objects.requireNonNull(type, "TransactionType must not be null");
        this.status = Objects.requireNonNull(status, "TransactionStatus must not be null");
        this.description = (description == null || description.isBlank()) ? null : description.trim();
        this.requestHash = requestHash;
        this.failureReason = (failureReason == null || failureReason.isBlank()) ? null : failureReason.trim();
        this.ownerUserId = Objects.requireNonNull(owner, "Owner user ID must not be null");
        this.operation = operation.trim();
        this.idempotencyKey = key.trim();
        this.createdAt = LocalDateTime.now();
    }

    @PrePersist
    protected void onCreate() {
        if (this.referenceId == null) {
            this.referenceId = UUID.randomUUID().toString();
        }
        if (this.createdAt == null) {
            this.createdAt = LocalDateTime.now();
        }
    }

    public Long getId() {
        return id;
    }

    public String getReferenceId() {
        return referenceId;
    }

    public Wallet getFromWallet() {
        return fromWallet;
    }

    public Wallet getToWallet() {
        return toWallet;
    }

    public String getSenderName() {
        return senderName;
    }

    public String getSenderEmail() {
        return senderEmail;
    }

    public String getRecipientName() {
        return recipientName;
    }

    public String getRecipientEmail() {
        return recipientEmail;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public BigDecimal getFromBalanceAfter() {
        return fromBalanceAfter;
    }

    public BigDecimal getToBalanceAfter() {
        return toBalanceAfter;
    }

    public TransactionType getType() {
        return type;
    }

    public TransactionStatus getStatus() {
        return status;
    }

    public String getDescription() {
        return description;
    }

    public String getRequestHash() {
        return requestHash;
    }

    public String getFailureReason() {
        return failureReason;
    }

    public Long getOwnerUserId() {
        return ownerUserId;
    }

    public String getOperation() {
        return operation;
    }

    public String getIdempotencyKey() {
        return idempotencyKey;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }
}
