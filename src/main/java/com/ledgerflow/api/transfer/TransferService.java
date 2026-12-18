package com.ledgerflow.api.transfer;

import com.ledgerflow.api.common.error.ConflictException;
import com.ledgerflow.api.common.error.NotFoundException;
import com.ledgerflow.api.idempotency.IdempotencyKey;
import com.ledgerflow.api.idempotency.IdempotencyKeyRepository;
import com.ledgerflow.api.idempotency.IdempotencyStatus;
import com.ledgerflow.api.ledger.LedgerEntry;
import com.ledgerflow.api.ledger.LedgerEntryRepository;
import com.ledgerflow.api.ledger.LedgerEntryType;
import com.ledgerflow.api.user.User;
import com.ledgerflow.api.user.UserRepository;
import com.ledgerflow.api.wallet.Wallet;
import com.ledgerflow.api.wallet.WalletRepository;
import jakarta.persistence.EntityManager;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Optional;
import java.util.UUID;

@Service
public class TransferService {

    private final UserRepository userRepository;
    private final WalletRepository walletRepository;
    private final TransferRepository transferRepository;
    private final LedgerEntryRepository ledgerEntryRepository;
    private final IdempotencyKeyRepository idempotencyKeyRepository;
    private final EntityManager entityManager;

    public TransferService(UserRepository userRepository,
                           WalletRepository walletRepository,
                           TransferRepository transferRepository,
                           LedgerEntryRepository ledgerEntryRepository,
                           IdempotencyKeyRepository idempotencyKeyRepository,
                           EntityManager entityManager) {
        this.userRepository = userRepository;
        this.walletRepository = walletRepository;
        this.transferRepository = transferRepository;
        this.ledgerEntryRepository = ledgerEntryRepository;
        this.idempotencyKeyRepository = idempotencyKeyRepository;
        this.entityManager = entityManager;
    }

    @Transactional(readOnly = true)
    public TransferResponse getForUser(UUID userId, UUID transferId) {
        Transfer transfer = transferRepository.findById(transferId)
                .orElseThrow(() -> new NotFoundException("Transfer not found."));
        Wallet wallet = walletRepository.findByUserId(userId)
                .orElseThrow(() -> new NotFoundException("Wallet not found for the authenticated user."));

        UUID walletId = wallet.getId();
        boolean participant = transfer.getSenderWallet().getId().equals(walletId)
                || transfer.getReceiverWallet().getId().equals(walletId);
        if (!participant) {
            throw new NotFoundException("Transfer not found.");
        }
        return TransferResponse.from(transfer);
    }

    @Transactional
    public TransferOutcome transfer(UUID userId, String idempotencyKey, TransferRequest request) {
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            throw new IllegalArgumentException("Idempotency-Key header is required.");
        }
        if (idempotencyKey.length() > 128) {
            throw new IllegalArgumentException("Idempotency-Key header must be at most 128 characters.");
        }
        if (request.receiverWalletId() == null) {
            throw new IllegalArgumentException("receiverWalletId is required.");
        }
        if (request.amount() == null || request.amount().signum() <= 0) {
            throw new IllegalArgumentException("Transfer amount must be greater than zero.");
        }

        String normalizedKey = idempotencyKey.trim();
        String requestHash = hashRequest(userId, request);

        User user = userRepository.findById(userId)
                .orElseThrow(() -> new NotFoundException("Authenticated user was not found."));

        Optional<IdempotencyKey> existingOpt =
                idempotencyKeyRepository.findByUserIdAndIdemKey(userId, normalizedKey);
        if (existingOpt.isPresent()) {
            return handleExisting(existingOpt.get(), requestHash);
        }

        IdempotencyKey key = new IdempotencyKey(user, normalizedKey, requestHash, IdempotencyStatus.IN_PROGRESS);
        idempotencyKeyRepository.saveAndFlush(key);

        Transfer transfer = executeTransfer(userId, request);

        key.markCompleted(transfer);
        idempotencyKeyRepository.save(key);

        return new TransferOutcome(TransferResponse.from(transfer), false);
    }

    private TransferOutcome handleExisting(IdempotencyKey existing, String requestHash) {
        if (!existing.getRequestHash().equals(requestHash)) {
            throw new ConflictException("Idempotency-Key has already been used with a different request payload.");
        }
        if (existing.getStatus() != IdempotencyStatus.COMPLETED || existing.getTransfer() == null) {
            throw new ConflictException("A transfer with this Idempotency-Key is already in progress. Retry shortly.");
        }
        return new TransferOutcome(TransferResponse.from(existing.getTransfer()), true);
    }

    private Transfer executeTransfer(UUID userId, TransferRequest request) {
        Wallet senderWallet = walletRepository.findByUserId(userId)
                .orElseThrow(() -> new NotFoundException("Wallet not found for the authenticated user."));

        UUID senderWalletId = senderWallet.getId();
        UUID receiverWalletId = request.receiverWalletId();

        if (senderWalletId.equals(receiverWalletId)) {
            throw new IllegalArgumentException("Sender and receiver wallets must be different.");
        }

        UUID firstId = senderWalletId.compareTo(receiverWalletId) < 0 ? senderWalletId : receiverWalletId;
        UUID secondId = senderWalletId.compareTo(receiverWalletId) < 0 ? receiverWalletId : senderWalletId;

        // Lock wallets in deterministic ID order to prevent deadlocks.
        Wallet firstLocked = walletRepository.findByIdForUpdate(firstId)
                .orElseThrow(() -> new NotFoundException("Wallet not found: " + firstId));
        Wallet secondLocked = walletRepository.findByIdForUpdate(secondId)
                .orElseThrow(() -> new NotFoundException("Wallet not found: " + secondId));

        // Refresh to ensure balances are current (avoid stale persistence-context snapshots).
        entityManager.refresh(firstLocked);
        entityManager.refresh(secondLocked);

        Wallet lockedSender = firstLocked.getId().equals(senderWalletId) ? firstLocked : secondLocked;
        Wallet lockedReceiver = firstLocked.getId().equals(receiverWalletId) ? firstLocked : secondLocked;

        if (!lockedSender.getCurrency().equalsIgnoreCase(lockedReceiver.getCurrency())) {
            throw new IllegalArgumentException(
                    "Currency mismatch: sender wallet is " + lockedSender.getCurrency()
                            + " and receiver wallet is " + lockedReceiver.getCurrency() + ".");
        }

        BigDecimal amount = request.amount();
        if (amount == null || amount.signum() <= 0) {
            throw new IllegalArgumentException("Transfer amount must be greater than zero.");
        }

        if (lockedSender.getBalance().compareTo(amount) < 0) {
            throw new ConflictException("Insufficient funds.");
        }

        lockedSender.debit(amount);
        lockedReceiver.credit(amount);

        Transfer transfer = new Transfer(
                lockedSender,
                lockedReceiver,
                amount,
                TransferStatus.COMPLETED,
                request.description()
        );
        transfer = transferRepository.save(transfer);

        // Double-entry ledger: DEBIT sender, CREDIT receiver.
        LedgerEntry debit = new LedgerEntry(
                transfer,
                lockedSender,
                LedgerEntryType.DEBIT,
                amount,
                lockedSender.getBalance()
        );
        LedgerEntry credit = new LedgerEntry(
                transfer,
                lockedReceiver,
                LedgerEntryType.CREDIT,
                amount,
                lockedReceiver.getBalance()
        );
        ledgerEntryRepository.save(debit);
        ledgerEntryRepository.save(credit);

        walletRepository.save(lockedSender);
        walletRepository.save(lockedReceiver);

        return transfer;
    }

    private String hashRequest(UUID userId, TransferRequest request) {
        String canonical = userId
                + "|" + request.receiverWalletId()
                + "|" + request.amount().stripTrailingZeros().toPlainString()
                + "|" + (request.description() == null ? "" : request.description());
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hashed = digest.digest(canonical.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hashed);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is not available", e);
        }
    }
}
