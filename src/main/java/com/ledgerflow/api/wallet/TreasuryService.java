package com.ledgerflow.api.wallet;

import com.ledgerflow.api.config.AppProperties;
import com.ledgerflow.api.ledger.LedgerEntry;
import com.ledgerflow.api.ledger.LedgerEntryRepository;
import com.ledgerflow.api.ledger.LedgerEntryType;
import com.ledgerflow.api.transfer.Transfer;
import com.ledgerflow.api.transfer.TransferRepository;
import com.ledgerflow.api.transfer.TransferStatus;
import com.ledgerflow.api.user.User;
import com.ledgerflow.api.user.UserRepository;
import jakarta.persistence.EntityManager;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.util.UUID;

@Service
public class TreasuryService {

    public static final String TREASURY_EMAIL = "treasury@ledgerflow.internal";
    private static final int TREASURY_ADVISORY_LOCK = 814217;
    private static final String UNUSABLE_PASSWORD_HASH = "{disabled}treasury-account-cannot-login";

    private final UserRepository userRepository;
    private final WalletRepository walletRepository;
    private final TransferRepository transferRepository;
    private final LedgerEntryRepository ledgerEntryRepository;
    private final EntityManager entityManager;
    private final JdbcTemplate jdbcTemplate;
    private final AppProperties appProperties;
    private final TransactionTemplate requiresNew;

    public TreasuryService(UserRepository userRepository,
                           WalletRepository walletRepository,
                           TransferRepository transferRepository,
                           LedgerEntryRepository ledgerEntryRepository,
                           EntityManager entityManager,
                           JdbcTemplate jdbcTemplate,
                           AppProperties appProperties,
                           org.springframework.transaction.PlatformTransactionManager transactionManager) {
        this.userRepository = userRepository;
        this.walletRepository = walletRepository;
        this.transferRepository = transferRepository;
        this.ledgerEntryRepository = ledgerEntryRepository;
        this.entityManager = entityManager;
        this.jdbcTemplate = jdbcTemplate;
        this.appProperties = appProperties;
        this.requiresNew = new TransactionTemplate(transactionManager);
        this.requiresNew.setPropagationBehavior(TransactionTemplate.PROPAGATION_REQUIRES_NEW);
    }

    /**
     * Credits a newly created wallet from the platform treasury and records the movement
     * as a normal double-entry transfer so the ledger can fully explain the balance.
     */
    @Transactional
    public void creditOpeningBalance(UUID receiverWalletId, BigDecimal amount) {
        if (amount == null || amount.signum() <= 0) {
            return;
        }

        UUID treasuryWalletId = requiresNew.execute(status -> ensureTreasuryWalletId());
        if (treasuryWalletId == null) {
            throw new IllegalStateException("Treasury wallet could not be provisioned.");
        }

        UUID firstId = treasuryWalletId.compareTo(receiverWalletId) < 0 ? treasuryWalletId : receiverWalletId;
        UUID secondId = treasuryWalletId.compareTo(receiverWalletId) < 0 ? receiverWalletId : treasuryWalletId;

        Wallet firstLocked = walletRepository.findByIdForUpdate(firstId)
                .orElseThrow(() -> new IllegalStateException("Wallet not found: " + firstId));
        Wallet secondLocked = walletRepository.findByIdForUpdate(secondId)
                .orElseThrow(() -> new IllegalStateException("Wallet not found: " + secondId));
        entityManager.refresh(firstLocked);
        entityManager.refresh(secondLocked);

        Wallet treasury = firstLocked.getId().equals(treasuryWalletId) ? firstLocked : secondLocked;
        Wallet receiver = firstLocked.getId().equals(receiverWalletId) ? firstLocked : secondLocked;

        if (treasury.getBalance().compareTo(amount) < 0) {
            throw new IllegalStateException("Treasury float is exhausted.");
        }

        treasury.debit(amount);
        receiver.credit(amount);

        Transfer transfer = transferRepository.save(new Transfer(
                treasury,
                receiver,
                amount,
                TransferStatus.COMPLETED,
                "Opening balance"
        ));
        ledgerEntryRepository.save(new LedgerEntry(
                transfer, treasury, LedgerEntryType.DEBIT, amount, treasury.getBalance()));
        ledgerEntryRepository.save(new LedgerEntry(
                transfer, receiver, LedgerEntryType.CREDIT, amount, receiver.getBalance()));
        walletRepository.save(treasury);
        walletRepository.save(receiver);
    }

    private UUID ensureTreasuryWalletId() {
        jdbcTemplate.execute("SELECT pg_advisory_xact_lock(" + TREASURY_ADVISORY_LOCK + ")");

        return userRepository.findByEmail(TREASURY_EMAIL)
                .map(user -> walletRepository.findByUserId(user.getId())
                        .orElseThrow(() -> new IllegalStateException("Treasury wallet is missing."))
                        .getId())
                .orElseGet(this::createTreasuryWallet);
    }

    private UUID createTreasuryWallet() {
        User user = userRepository.saveAndFlush(new User(TREASURY_EMAIL, UNUSABLE_PASSWORD_HASH));
        Wallet wallet = walletRepository.saveAndFlush(new Wallet(
                user,
                appProperties.getWallet().getTreasuryBalance(),
                "USD"
        ));
        return wallet.getId();
    }
}
