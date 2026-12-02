package com.rushgun.wallet.controller;

import com.rushgun.wallet.dto.AuthDtos.UserProfileResponse;
import com.rushgun.wallet.dto.WalletDtos.TransactionResponse;
import com.rushgun.wallet.dto.WalletDtos.WalletResponse;
import com.rushgun.wallet.entity.TransactionStatus;
import com.rushgun.wallet.entity.TransactionType;
import com.rushgun.wallet.service.AdminService;
import org.springframework.data.domain.Page;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/admin")
@PreAuthorize("hasRole('ADMIN')")
public class AdminController {

    private final AdminService service;

    public AdminController(AdminService service) {
        this.service = service;
    }

    @GetMapping("/users")
    public ResponseEntity<Page<UserProfileResponse>> users(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(service.users(page, size));
    }

    @GetMapping("/wallets")
    public ResponseEntity<Page<WalletResponse>> wallets(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(service.wallets(page, size));
    }

    @PatchMapping("/wallets/{walletId}/freeze")
    public ResponseEntity<WalletResponse> freezeWallet(@PathVariable Long walletId) {
        return ResponseEntity.ok(service.freezeWallet(walletId));
    }

    @PatchMapping("/wallets/{walletId}/unfreeze")
    public ResponseEntity<WalletResponse> unfreezeWallet(@PathVariable Long walletId) {
        return ResponseEntity.ok(service.unfreezeWallet(walletId));
    }

    @GetMapping("/transactions")
    public ResponseEntity<Page<TransactionResponse>> transactions(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) TransactionType type,
            @RequestParam(required = false) TransactionStatus status,
            @RequestParam(required = false) String email) {
        return ResponseEntity.ok(service.transactions(page, size, type, status, email));
    }
}
