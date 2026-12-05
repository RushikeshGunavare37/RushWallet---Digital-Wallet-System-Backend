package com.rushgun.wallet.controller;

import com.rushgun.wallet.dto.WalletDtos.AmountRequest;
import com.rushgun.wallet.dto.WalletDtos.RecipientLookupResponse;
import com.rushgun.wallet.dto.WalletDtos.TransactionResponse;
import com.rushgun.wallet.dto.WalletDtos.TransferRequest;
import com.rushgun.wallet.dto.WalletDtos.WalletResponse;
import com.rushgun.wallet.dto.WalletDtos.WalletSummaryResponse;
import com.rushgun.wallet.entity.TransactionType;
import com.rushgun.wallet.security.SecurityUtils;
import com.rushgun.wallet.service.WalletService;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;

@RestController
@RequestMapping("/wallet")
public class WalletController {

    private static final String IDEMPOTENCY_HEADER = "Idempotency-Key";

    private final WalletService service;

    public WalletController(WalletService service) {
        this.service = service;
    }

    @GetMapping
    public ResponseEntity<WalletResponse> wallet(Authentication authentication) {
        String email = SecurityUtils.extractEmail(authentication);
        return ResponseEntity.ok(service.getWallet(email));
    }

    @GetMapping("/summary")
    public ResponseEntity<WalletSummaryResponse> summary(Authentication authentication) {
        String email = SecurityUtils.extractEmail(authentication);
        return ResponseEntity.ok(service.getSummary(email));
    }

    @GetMapping("/recipient")
    public ResponseEntity<RecipientLookupResponse> lookupRecipient(
            Authentication authentication,
            @RequestParam(required = false) String email,
            @RequestParam(required = false) String mobileNumber) {
        String senderEmail = SecurityUtils.extractEmail(authentication);
        return ResponseEntity.ok(service.lookupRecipient(senderEmail, email, mobileNumber));
    }

    @PostMapping("/add")
    public ResponseEntity<TransactionResponse> add(
            Authentication authentication,
            @RequestHeader(IDEMPOTENCY_HEADER) String idempotencyKey,
            @Valid @RequestBody AmountRequest request) {
        String email = SecurityUtils.extractEmail(authentication);
        return ResponseEntity.ok(service.add(email, request.amount(), idempotencyKey, request.description()));
    }

    @PostMapping("/withdraw")
    public ResponseEntity<TransactionResponse> withdraw(
            Authentication authentication,
            @RequestHeader(IDEMPOTENCY_HEADER) String idempotencyKey,
            @Valid @RequestBody AmountRequest request) {
        String email = SecurityUtils.extractEmail(authentication);
        return ResponseEntity.ok(service.withdraw(email, request.amount(), idempotencyKey, request.description()));
    }

    @PostMapping("/transfer")
    public ResponseEntity<TransactionResponse> transfer(
            Authentication authentication,
            @RequestHeader(IDEMPOTENCY_HEADER) String idempotencyKey,
            @Valid @RequestBody TransferRequest request) {
        String email = SecurityUtils.extractEmail(authentication);
        return ResponseEntity.ok(service.transfer(email, request, idempotencyKey));
    }

    @GetMapping("/transactions")
    public ResponseEntity<Page<TransactionResponse>> history(
            Authentication authentication,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(required = false) TransactionType type,
            @RequestParam(defaultValue = "ALL") String direction,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime to) {
        String email = SecurityUtils.extractEmail(authentication);
        return ResponseEntity.ok(service.history(email, page, size, type, direction, from, to));
    }

    @GetMapping("/transactions/{id}")
    public ResponseEntity<TransactionResponse> transactionById(
            Authentication authentication,
            @PathVariable Long id) {
        String email = SecurityUtils.extractEmail(authentication);
        return ResponseEntity.ok(service.getTransaction(email, id));
    }
}
