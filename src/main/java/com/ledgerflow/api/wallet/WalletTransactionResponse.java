package com.ledgerflow.api.wallet;

import com.ledgerflow.api.ledger.LedgerEntry;
import com.ledgerflow.api.ledger.LedgerEntryType;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

public record WalletTransactionResponse(
        UUID ledgerEntryId,
        UUID transferId,
        LedgerEntryType type,
        BigDecimal amount,
        BigDecimal balanceAfter,
        String description,
        OffsetDateTime createdAt
) {
    public static WalletTransactionResponse from(LedgerEntry entry) {
        return new WalletTransactionResponse(
                entry.getId(),
                entry.getTransfer().getId(),
                entry.getEntryType(),
                entry.getAmount(),
                entry.getBalanceAfter(),
                entry.getTransfer().getDescription(),
                entry.getCreatedAt()
        );
    }
}
