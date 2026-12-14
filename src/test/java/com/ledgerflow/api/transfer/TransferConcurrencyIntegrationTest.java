package com.ledgerflow.api.transfer;

import com.ledgerflow.api.auth.AuthService;
import com.ledgerflow.api.auth.RegisterRequest;
import com.ledgerflow.api.ledger.LedgerEntryRepository;
import com.ledgerflow.api.wallet.WalletRepository;
import com.ledgerflow.api.wallet.WalletResponse;
import com.ledgerflow.api.wallet.WalletService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.Pageable;
import org.springframework.jdbc.core.JdbcTemplate;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest
class TransferConcurrencyIntegrationTest {

    @Autowired
    private AuthService authService;

    @Autowired
    private WalletService walletService;

    @Autowired
    private TransferService transferService;

    @Autowired
    private WalletRepository walletRepository;

    @Autowired
    private LedgerEntryRepository ledgerEntryRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @BeforeEach
    void cleanDatabase() {
        // Clean in FK-safe order. Keeps schema/migrations intact.
        jdbcTemplate.execute("DELETE FROM idempotency_keys");
        jdbcTemplate.execute("DELETE FROM ledger_entries");
        jdbcTemplate.execute("DELETE FROM transfers");
        jdbcTemplate.execute("DELETE FROM wallets");
        jdbcTemplate.execute("DELETE FROM users");
    }

    @Test
    void concurrentTransfers_shouldPreserveExactBalancesAndLedgerIntegrity() throws Exception {
        // Arrange: two users with 1000.00 initial balance each.
        var alice = authService.register(new RegisterRequest("alice-concurrency@example.com", "Password123!"));
        var bob = authService.register(new RegisterRequest("bob-concurrency@example.com", "Password123!"));

        WalletResponse aliceWallet = walletService.getMyWallet(alice.userId());
        WalletResponse bobWallet = walletService.getMyWallet(bob.userId());
        UUID bobWalletId = bobWallet.walletId();

        int threads = 20;
        BigDecimal amount = new BigDecimal("10.00");
        ExecutorService executor = Executors.newFixedThreadPool(threads);
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<TransferResponse>> futures = new ArrayList<>();

        // Act: fire 20 concurrent transfers from Alice to Bob.
        for (int i = 0; i < threads; i++) {
            final int index = i;
            futures.add(executor.submit(() -> {
                ready.countDown();
                assertTrue(start.await(10, TimeUnit.SECONDS), "Start latch timed out");
                return transferService.transfer(
                        alice.userId(),
                        "concurrent-key-" + index,
                        new TransferRequest(bobWalletId, amount, "concurrent transfer " + index)
                );
            }));
        }

        assertTrue(ready.await(10, TimeUnit.SECONDS), "Workers did not become ready in time");
        start.countDown();

        List<TransferResponse> results = new ArrayList<>();
        List<Throwable> errors = Collections.synchronizedList(new ArrayList<>());
        for (Future<TransferResponse> future : futures) {
            try {
                results.add(future.get(30, TimeUnit.SECONDS));
            } catch (Exception e) {
                errors.add(rootCause(e));
            }
        }

        executor.shutdown();
        assertTrue(executor.awaitTermination(10, TimeUnit.SECONDS), "Executor did not terminate");

        // Assert: no failures, exact balances, no lost updates.
        assertEquals(List.of(), errors.stream().map(t -> t.getClass().getName() + ": " + t.getMessage()).toList(),
                "No transfer should fail");
        assertEquals(threads, results.size());

        WalletResponse aliceAfter = walletService.getMyWallet(alice.userId());
        WalletResponse bobAfter = walletService.getMyWallet(bob.userId());

        assertEquals(0, new BigDecimal("800.0000").compareTo(aliceAfter.balance()),
                "Alice balance must be exactly 800.0000 after 20 concurrent debits of 10.00");
        assertEquals(0, new BigDecimal("1200.0000").compareTo(bobAfter.balance()),
                "Bob balance must be exactly 1200.0000 after 20 concurrent credits of 10.00");

        // Ledger integrity for these wallets: 20 debits + 20 credits.
        long aliceLedgerEntries = ledgerEntryRepository
                .findByWalletIdOrderByCreatedAtDesc(aliceWallet.walletId(), Pageable.unpaged())
                .getTotalElements();
        long bobLedgerEntries = ledgerEntryRepository
                .findByWalletIdOrderByCreatedAtDesc(bobWallet.walletId(), Pageable.unpaged())
                .getTotalElements();
        assertEquals(20, aliceLedgerEntries, "Alice must have exactly 20 ledger entries (one per transfer)");
        assertEquals(20, bobLedgerEntries, "Bob must have exactly 20 ledger entries (one per transfer)");

        // Extra safety: no negative balances in DB.
        walletRepository.findAll().forEach(wallet ->
                assertTrue(wallet.getBalance().compareTo(BigDecimal.ZERO) >= 0,
                        "Wallet balance must never be negative: " + wallet.getId()));
    }

    @Test
    void concurrentTransfers_sameIdempotencyKey_shouldApplyOnlyOneDebit() throws Exception {
        // Arrange
        var alice = authService.register(new RegisterRequest("alice-idem@example.com", "Password123!"));
        var bob = authService.register(new RegisterRequest("bob-idem@example.com", "Password123!"));

        WalletResponse aliceWallet = walletService.getMyWallet(alice.userId());
        WalletResponse bobWallet = walletService.getMyWallet(bob.userId());
        UUID bobWalletId = bobWallet.walletId();

        int threads = 20;
        BigDecimal amount = new BigDecimal("25.00");
        ExecutorService executor = Executors.newFixedThreadPool(threads);
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<String>> futures = new ArrayList<>();

        // Act: same idempotency key for all concurrent requests.
        for (int i = 0; i < threads; i++) {
            futures.add(executor.submit(() -> {
                ready.countDown();
                assertTrue(start.await(10, TimeUnit.SECONDS), "Start latch timed out");
                try {
                    TransferResponse response = transferService.transfer(
                            alice.userId(),
                            "same-key-concurrent",
                            new TransferRequest(bobWalletId, amount, "duplicate concurrent")
                    );
                    return "OK:" + response.transferId();
                } catch (Exception e) {
                    // Under contention, duplicates may surface as in-progress/conflict; retries are safe by design.
                    return "ERR:" + rootCause(e).getClass().getSimpleName();
                }
            }));
        }

        assertTrue(ready.await(10, TimeUnit.SECONDS), "Workers did not become ready in time");
        start.countDown();

        List<String> outcomes = new ArrayList<>();
        for (Future<String> future : futures) {
            outcomes.add(future.get(30, TimeUnit.SECONDS));
        }
        executor.shutdown();
        assertTrue(executor.awaitTermination(10, TimeUnit.SECONDS));

        WalletResponse aliceAfter = walletService.getMyWallet(alice.userId());
        WalletResponse bobAfter = walletService.getMyWallet(bob.userId());

        // Assert: only one transfer's effect is applied.
        assertEquals(0, new BigDecimal("975.0000").compareTo(aliceAfter.balance()),
                "Alice balance must reflect exactly one 25.00 debit");
        assertEquals(0, new BigDecimal("1025.0000").compareTo(bobAfter.balance()),
                "Bob balance must reflect exactly one 25.00 credit");

        long aliceLedgerEntries = ledgerEntryRepository
                .findByWalletIdOrderByCreatedAtDesc(aliceWallet.walletId(), Pageable.unpaged())
                .getTotalElements();
        long bobLedgerEntries = ledgerEntryRepository
                .findByWalletIdOrderByCreatedAtDesc(bobWallet.walletId(), Pageable.unpaged())
                .getTotalElements();
        assertEquals(1, aliceLedgerEntries, "Only one debit ledger entry must exist for Alice");
        assertEquals(1, bobLedgerEntries, "Only one credit ledger entry must exist for Bob");
        assertTrue(outcomes.stream().anyMatch(o -> o.startsWith("OK:")), "At least one request should succeed");
    }

    private static Throwable rootCause(Throwable t) {
        Throwable cur = t;
        while (cur.getCause() != null && cur.getCause() != cur) {
            cur = cur.getCause();
        }
        return cur;
    }
}
