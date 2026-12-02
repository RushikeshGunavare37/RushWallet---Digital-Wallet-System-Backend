package com.rushgun.wallet.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import jakarta.persistence.Version;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.Objects;

@Entity
@Table(name = "wallets", uniqueConstraints = @UniqueConstraint(columnNames = "user_id"))
public class Wallet {

    private static final int CURRENCY_SCALE = 2;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @OneToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false, unique = true)
    private AppUser user;

    @Column(nullable = false, precision = 19, scale = 2)
    private BigDecimal balance = BigDecimal.ZERO.setScale(CURRENCY_SCALE, RoundingMode.HALF_UP);

    @Enumerated(EnumType.STRING)
    @Column(length = 20)
    private WalletStatus status = WalletStatus.ACTIVE;

    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    @Version
    private Long version;

    protected Wallet() {
    }

    public Wallet(AppUser user) {
        this.user = Objects.requireNonNull(user, "User must not be null");
        this.balance = BigDecimal.ZERO.setScale(CURRENCY_SCALE, RoundingMode.HALF_UP);
        this.status = WalletStatus.ACTIVE;
        this.createdAt = LocalDateTime.now();
    }

    @PrePersist
    protected void onCreate() {
        if (this.status == null) {
            this.status = WalletStatus.ACTIVE;
        }
        if (this.createdAt == null) {
            this.createdAt = LocalDateTime.now();
        }
    }

    public Long getId() {
        return id;
    }

    public AppUser getUser() {
        return user;
    }

    public BigDecimal getBalance() {
        return balance;
    }

    public WalletStatus getStatus() {
        return status != null ? status : WalletStatus.ACTIVE;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public Long getVersion() {
        return version;
    }

    public boolean isFrozen() {
        return this.status == WalletStatus.FROZEN;
    }

    public void freeze() {
        this.status = WalletStatus.FROZEN;
    }

    public void unfreeze() {
        this.status = WalletStatus.ACTIVE;
    }

    public void credit(BigDecimal amount) {
        ensureActive();
        BigDecimal normalizedAmount = validatePositiveAmount(amount);
        BigDecimal current = this.balance == null
                ? BigDecimal.ZERO.setScale(CURRENCY_SCALE, RoundingMode.HALF_UP)
                : this.balance;
        this.balance = current.add(normalizedAmount).setScale(CURRENCY_SCALE, RoundingMode.HALF_UP);
    }

    public void debit(BigDecimal amount) {
        ensureActive();
        BigDecimal normalizedAmount = validatePositiveAmount(amount);
        BigDecimal current = this.balance == null
                ? BigDecimal.ZERO.setScale(CURRENCY_SCALE, RoundingMode.HALF_UP)
                : this.balance;
        if (current.compareTo(normalizedAmount) < 0) {
            throw new IllegalStateException("Insufficient wallet balance");
        }
        this.balance = current.subtract(normalizedAmount).setScale(CURRENCY_SCALE, RoundingMode.HALF_UP);
    }

    private void ensureActive() {
        if (isFrozen()) {
            throw new IllegalStateException("Wallet is frozen");
        }
    }

    private BigDecimal validatePositiveAmount(BigDecimal amount) {
        if (amount == null || amount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("Amount must be greater than zero");
        }
        return amount.setScale(CURRENCY_SCALE, RoundingMode.HALF_UP);
    }
}
