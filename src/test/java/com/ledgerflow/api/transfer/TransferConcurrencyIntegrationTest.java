package com.ledgerflow.api.transfer;

import com.ledgerflow.api.auth.AuthService;
import com.ledgerflow.api.auth.RegisterRequest;
import com.ledgerflow.api.common.error.ConflictException;
import com.ledgerflow.api.ledger.LedgerEntryRepository;
import com.ledgerflow.api.support.AbstractIntegrationTest;
import com.ledgerflow.api.wallet.ReconciliationStatus;
import com.ledgerflow.api.wallet.WalletRepository;
import com.ledgerflow.api.wallet.WalletResponse;
import com.ledgerflow.api.wallet.WalletService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Pageable;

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
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TransferConcurrencyIntegrationTest extends AbstractIntegrationTest {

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

    @Test
    void concurrentTransfers_shouldPreserveExactBalancesAndLedgerIntegrity() throws Exception {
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

        for (int i = 0; i < threads; i++) {
            final int index = i;
            futures.add(executor.submit(() -> {
                ready.countDown();
                assertTrue(start.await(10, TimeUnit.SECONDS), "Start latch timed out");
                return transferService.transfer(
                        alice.userId(),
                        "concurrent-key-" + index,
                        new TransferRequest(bobWalletId, amount, "concurrent transfer " + index)
                ).transfer();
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

        assertEquals(List.of(), errors.stream().map(t -> t.getClass().getName() + ": " + t.getMessage()).toList(),
                "No transfer should fail");
        assertEquals(threads, results.size());

        WalletResponse aliceAfter = walletService.getMyWallet(alice.userId());
        WalletResponse bobAfter = walletService.getMyWallet(bob.userId());

        assertEquals(0, new BigDecimal("800.0000").compareTo(aliceAfter.balance()),
                "Alice balance must be exactly 800.0000 after 20 concurrent debits of 10.00");
        assertEquals(0, new BigDecimal("1200.0000").compareTo(bobAfter.balance()),
                "Bob balance must be exactly 1200.0000 after 20 concurrent credits of 10.00");

        // Opening sandbox credit plus one ledger row per transfer.
        long aliceLedgerEntries = ledgerEntryRepository
                .findByWalletIdOrderByCreatedAtDesc(aliceWallet.walletId(), Pageable.unpaged())
                .getTotalElements();
        long bobLedgerEntries = ledgerEntryRepository
                .findByWalletIdOrderByCreatedAtDesc(bobWallet.walletId(), Pageable.unpaged())
                .getTotalElements();
        assertEquals(21, aliceLedgerEntries, "Alice must have the opening credit plus 20 transfer debits");
        assertEquals(21, bobLedgerEntries, "Bob must have the opening credit plus 20 transfer credits");

        walletRepository.findAll().forEach(wallet ->
                assertTrue(wallet.getBalance().compareTo(BigDecimal.ZERO) >= 0,
                        "Wallet balance must never be negative: " + wallet.getId()));

        assertEquals(ReconciliationStatus.BALANCED, walletService.reconcile(alice.userId()).status());
        assertEquals(ReconciliationStatus.BALANCED, walletService.reconcile(bob.userId()).status());
    }

    @Test
    void concurrentTransfers_sameIdempotencyKey_shouldApplyOnlyOneDebit() throws Exception {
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

        for (int i = 0; i < threads; i++) {
            futures.add(executor.submit(() -> {
                ready.countDown();
                assertTrue(start.await(10, TimeUnit.SECONDS), "Start latch timed out");
                try {
                    TransferResponse response = transferService.transfer(
                            alice.userId(),
                            "same-key-concurrent",
                            new TransferRequest(bobWalletId, amount, "duplicate concurrent")
                    ).transfer();
                    return "OK:" + response.transferId();
                } catch (Exception e) {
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
        assertEquals(2, aliceLedgerEntries, "Alice must have the opening credit plus one debit");
        assertEquals(2, bobLedgerEntries, "Bob must have the opening credit plus one credit");
        assertTrue(outcomes.stream().anyMatch(o -> o.startsWith("OK:")), "At least one request should succeed");
        assertEquals(ReconciliationStatus.BALANCED, walletService.reconcile(alice.userId()).status());
    }

    @Test
    void concurrentTransfers_insufficientFundsRace_neverGoesNegative() throws Exception {
        var alice = authService.register(new RegisterRequest("alice-race@example.com", "Password123!"));
        var bob = authService.register(new RegisterRequest("bob-race@example.com", "Password123!"));
        UUID bobWalletId = walletService.getMyWallet(bob.userId()).walletId();

        int threads = 20;
        BigDecimal amount = new BigDecimal("100.00");
        ExecutorService executor = Executors.newFixedThreadPool(threads);
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Boolean>> futures = new ArrayList<>();

        for (int i = 0; i < threads; i++) {
            final int index = i;
            futures.add(executor.submit(() -> {
                ready.countDown();
                assertTrue(start.await(10, TimeUnit.SECONDS), "Start latch timed out");
                try {
                    transferService.transfer(
                            alice.userId(),
                            "race-key-" + index,
                            new TransferRequest(bobWalletId, amount, "race " + index)
                    );
                    return true;
                } catch (Exception e) {
                    assertInstanceOf(ConflictException.class, rootCause(e));
                    assertTrue(rootCause(e).getMessage().contains("Insufficient funds"));
                    return false;
                }
            }));
        }

        assertTrue(ready.await(10, TimeUnit.SECONDS), "Workers did not become ready in time");
        start.countDown();

        int successes = 0;
        for (Future<Boolean> future : futures) {
            if (future.get(30, TimeUnit.SECONDS)) {
                successes++;
            }
        }
        executor.shutdown();
        assertTrue(executor.awaitTermination(10, TimeUnit.SECONDS));

        assertEquals(10, successes, "Exactly ten 100.00 debits fit in a 1000.00 balance");
        assertEquals(0, new BigDecimal("0.0000").compareTo(walletService.getMyWallet(alice.userId()).balance()));
        assertEquals(0, new BigDecimal("2000.0000").compareTo(walletService.getMyWallet(bob.userId()).balance()));
        walletRepository.findAll().forEach(wallet ->
                assertTrue(wallet.getBalance().compareTo(BigDecimal.ZERO) >= 0,
                        "Wallet balance must never be negative: " + wallet.getId()));
        assertEquals(ReconciliationStatus.BALANCED, walletService.reconcile(alice.userId()).status());
        assertEquals(ReconciliationStatus.BALANCED, walletService.reconcile(bob.userId()).status());
    }

    private static Throwable rootCause(Throwable t) {
        Throwable cur = t;
        while (cur.getCause() != null && cur.getCause() != cur) {
            cur = cur.getCause();
        }
        return cur;
    }
}
