package com.rushgun.wallet.service;

import com.rushgun.wallet.dto.AuthDtos.UserProfileResponse;
import com.rushgun.wallet.dto.WalletDtos.TransactionResponse;
import com.rushgun.wallet.dto.WalletDtos.WalletResponse;
import com.rushgun.wallet.entity.TransactionStatus;
import com.rushgun.wallet.entity.TransactionType;
import com.rushgun.wallet.entity.Wallet;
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

@Service
public class AdminService {

    private final UserRepository users;
    private final WalletRepository wallets;
    private final WalletTransactionRepository tx;

    public AdminService(
            UserRepository users,
            WalletRepository wallets,
            WalletTransactionRepository tx) {
        this.users = users;
        this.wallets = wallets;
        this.tx = tx;
    }

    @Transactional(readOnly = true)
    public Page<UserProfileResponse> users(int page, int size) {
        Pageable pageable = ValidationUtils.createPageable(page, size, Sort.by(Sort.Direction.ASC, "id"));
        return users.findAll(pageable).map(UserProfileResponse::from);
    }

    @Transactional(readOnly = true)
    public Page<WalletResponse> wallets(int page, int size) {
        Pageable pageable = ValidationUtils.createPageable(page, size, Sort.by(Sort.Direction.ASC, "id"));
        return wallets.findAll(pageable).map(WalletResponse::from);
    }

    @Transactional
    public WalletResponse freezeWallet(Long walletId) {
        Wallet wallet = wallets.findWithUserById(walletId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Wallet not found"));
        wallet.freeze();
        return WalletResponse.from(wallet);
    }

    @Transactional
    public WalletResponse unfreezeWallet(Long walletId) {
        Wallet wallet = wallets.findWithUserById(walletId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Wallet not found"));
        wallet.unfreeze();
        return WalletResponse.from(wallet);
    }

    @Transactional(readOnly = true)
    public Page<TransactionResponse> transactions(
            int page,
            int size,
            TransactionType type,
            TransactionStatus status,
            String email) {
        Pageable pageable = ValidationUtils.createPageable(
                page,
                size,
                Sort.by(Sort.Direction.DESC, "createdAt", "id")
        );
        String normalizedEmail = (email == null || email.isBlank())
                ? null
                : ValidationUtils.normalizeEmail(email);
        return tx.findAdminTransactions(type, status, normalizedEmail, pageable)
                .map(TransactionResponse::from);
    }
}
