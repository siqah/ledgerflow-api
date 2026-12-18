package com.ledgerflow.api.transfer;

public record TransferOutcome(TransferResponse transfer, boolean replayed) {
}
