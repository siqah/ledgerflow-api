package com.ledgerflow.api.wallet;

import com.ledgerflow.api.common.error.NotFoundException;
import com.ledgerflow.api.config.AppProperties;
import com.ledgerflow.api.ledger.LedgerEntry;
import com.ledgerflow.api.ledger.LedgerEntryRepository;
import com.ledgerflow.api.ledger.LedgerEntryType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.UUID;

@Service
public class WalletService {

    private static final Logger log = LoggerFactory.getLogger(WalletService.class);

    private final WalletRepository walletRepository;
    private final LedgerEntryRepository ledgerEntryRepository;
    private final int maxPageSize;

    public WalletService(WalletRepository walletRepository,
                         LedgerEntryRepository ledgerEntryRepository,
                         AppProperties appProperties) {
        this.walletRepository = walletRepository;
        this.ledgerEntryRepository = ledgerEntryRepository;
        this.maxPageSize = appProperties.getPagination().getMaxPageSize();
    }

    @Transactional(readOnly = true)
    public WalletResponse getMyWallet(UUID userId) {
        Wallet wallet = walletRepository.findByUserId(userId)
                .orElseThrow(() -> new NotFoundException("Wallet not found for the authenticated user."));
        return WalletResponse.from(wallet);
    }

    @Transactional(readOnly = true)
    public Page<WalletTransactionResponse> getMyTransactions(UUID userId,
                                                             Pageable pageable,
                                                             Integer requestedPageSize,
                                                             LedgerEntryType type) {
        enforcePageSize(pageable, requestedPageSize);
        Wallet wallet = walletRepository.findByUserId(userId)
                .orElseThrow(() -> new NotFoundException("Wallet not found for the authenticated user."));
        Page<LedgerEntry> entries = type == null
                ? ledgerEntryRepository.findByWalletIdOrderByCreatedAtDesc(wallet.getId(), pageable)
                : ledgerEntryRepository.findByWalletIdAndEntryTypeOrderByCreatedAtDesc(wallet.getId(), type, pageable);
        return entries.map(WalletTransactionResponse::from);
    }

    @Transactional(readOnly = true)
    public ReconciliationResponse reconcile(UUID userId) {
        Wallet wallet = walletRepository.findByUserId(userId)
                .orElseThrow(() -> new NotFoundException("Wallet not found for the authenticated user."));

        BigDecimal credits = zeroIfNull(ledgerEntryRepository.sumAmountByWalletAndType(
                wallet.getId(), LedgerEntryType.CREDIT));
        BigDecimal debits = zeroIfNull(ledgerEntryRepository.sumAmountByWalletAndType(
                wallet.getId(), LedgerEntryType.DEBIT));
        BigDecimal computed = credits.subtract(debits);
        BigDecimal stored = wallet.getBalance();
        BigDecimal drift = stored.subtract(computed);
        ReconciliationStatus status = drift.compareTo(BigDecimal.ZERO) == 0
                ? ReconciliationStatus.BALANCED
                : ReconciliationStatus.DRIFT_DETECTED;
        long entryCount = ledgerEntryRepository.countByWalletId(wallet.getId());

        if (status == ReconciliationStatus.DRIFT_DETECTED) {
            log.warn("Balance drift detected for wallet {} stored={} computed={} drift={}",
                    wallet.getId(), stored, computed, drift);
        }

        return new ReconciliationResponse(
                wallet.getId(),
                wallet.getCurrency(),
                stored,
                computed,
                drift,
                status,
                entryCount
        );
    }

    private void enforcePageSize(Pageable pageable, Integer requestedPageSize) {
        if (requestedPageSize != null && (requestedPageSize < 1 || requestedPageSize > maxPageSize)) {
            throw new IllegalArgumentException("Page size must be between 1 and " + maxPageSize + ".");
        }
        if (pageable.getPageSize() > maxPageSize) {
            throw new IllegalArgumentException("Page size must be between 1 and " + maxPageSize + ".");
        }
        if (pageable.getPageNumber() < 0) {
            throw new IllegalArgumentException("Page index must not be negative.");
        }
    }

    private static BigDecimal zeroIfNull(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }
}
