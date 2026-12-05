package com.rushgun.wallet;

import com.rushgun.wallet.dto.AuthDtos.RegisterRequest;
import com.rushgun.wallet.dto.WalletDtos.TransferRequest;
import com.rushgun.wallet.security.AuthRateLimitFilter;
import com.rushgun.wallet.service.AuthService;
import com.rushgun.wallet.service.WalletService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;

@SpringBootTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ActiveProfiles("test")
class WalletConcurrencyTests {

    @Autowired
    private AuthService authService;

    @Autowired
    private WalletService walletService;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private AuthRateLimitFilter rateLimitFilter;

    @BeforeEach
    void setUp() {
        rateLimitFilter.reset();
        jdbc.update("DELETE FROM password_reset_tokens");
        jdbc.update("DELETE FROM refresh_tokens");
        jdbc.update("DELETE FROM wallet_transactions");
        jdbc.update("DELETE FROM wallets");
        jdbc.update("DELETE FROM users");

        authService.register(new RegisterRequest(
                "Alice Concurrent",
                "alice.conc@example.com",
                "Password123",
                "9111111111",
                LocalDate.of(1995, 1, 1)
        ));
        authService.register(new RegisterRequest(
                "Bob Concurrent",
                "bob.conc@example.com",
                "Password123",
                "9222222222",
                LocalDate.of(1996, 1, 1)
        ));

        walletService.add("alice.conc@example.com", new BigDecimal("500.00"), "init-a", "seed");
        walletService.add("bob.conc@example.com", new BigDecimal("500.00"), "init-b", "seed");
    }

    @Test
    void concurrentBidirectionalTransfersNeverDeadlockAndConserveBalance() throws Exception {
        int pairs = 6;
        int totalThreads = pairs * 2;
        ExecutorService pool = Executors.newFixedThreadPool(totalThreads);
        CountDownLatch ready = new CountDownLatch(totalThreads);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Boolean>> futures = new ArrayList<>();

        for (int i = 0; i < pairs; i++) {
            final int idx = i;
            futures.add(pool.submit((Callable<Boolean>) () -> {
                ready.countDown();
                start.await(5, TimeUnit.SECONDS);
                walletService.transfer(
                        "alice.conc@example.com",
                        new TransferRequest("bob.conc@example.com", null, new BigDecimal("10.00"), "a2b-" + idx),
                        "a2b-" + idx
                );
                return true;
            }));
            futures.add(pool.submit((Callable<Boolean>) () -> {
                ready.countDown();
                start.await(5, TimeUnit.SECONDS);
                walletService.transfer(
                        "bob.conc@example.com",
                        new TransferRequest("alice.conc@example.com", null, new BigDecimal("10.00"), "b2a-" + idx),
                        "b2a-" + idx
                );
                return true;
            }));
        }

        ready.await(5, TimeUnit.SECONDS);
        start.countDown();

        for (Future<Boolean> f : futures) {
            f.get(15, TimeUnit.SECONDS);
        }
        pool.shutdown();

        BigDecimal aliceBal = walletService.getWallet("alice.conc@example.com").balance();
        BigDecimal bobBal = walletService.getWallet("bob.conc@example.com").balance();
        assertEquals(0, new BigDecimal("500.00").compareTo(aliceBal));
        assertEquals(0, new BigDecimal("500.00").compareTo(bobBal));
    }

    @Test
    void concurrentDuplicateIdempotencyKeysCreditOnlyOnce() throws Exception {
        int threads = 5;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Boolean>> futures = new ArrayList<>();

        for (int i = 0; i < threads; i++) {
            futures.add(pool.submit((Callable<Boolean>) () -> {
                ready.countDown();
                start.await(5, TimeUnit.SECONDS);
                try {
                    walletService.add("alice.conc@example.com", new BigDecimal("100.00"), "same-key-race", "race");
                } catch (Exception ignored) {
                    // Concurrent unique-constraint winner may save first; verify total balance below
                }
                return true;
            }));
        }

        ready.await(5, TimeUnit.SECONDS);
        start.countDown();

        for (Future<Boolean> f : futures) {
            f.get(15, TimeUnit.SECONDS);
        }
        pool.shutdown();

        BigDecimal aliceBal = walletService.getWallet("alice.conc@example.com").balance();
        assertEquals(0, new BigDecimal("600.00").compareTo(aliceBal));
    }
}
