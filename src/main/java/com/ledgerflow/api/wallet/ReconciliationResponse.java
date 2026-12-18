package com.ledgerflow.api.wallet;

import java.math.BigDecimal;
import java.util.UUID;

public record ReconciliationResponse(
        UUID walletId,
        String currency,
        BigDecimal storedBalance,
        BigDecimal computedBalance,
        BigDecimal drift,
        ReconciliationStatus status,
        long ledgerEntryCount
) {
}
