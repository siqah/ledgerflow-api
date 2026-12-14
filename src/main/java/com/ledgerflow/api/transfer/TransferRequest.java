package com.ledgerflow.api.transfer;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.util.UUID;

public record TransferRequest(
        @NotNull UUID receiverWalletId,
        @NotNull @DecimalMin(value = "0.0001", inclusive = true) @Digits(integer = 15, fraction = 4) BigDecimal amount,
        @Size(max = 255) String description
) {
}
