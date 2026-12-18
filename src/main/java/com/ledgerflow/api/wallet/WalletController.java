package com.ledgerflow.api.wallet;

import com.ledgerflow.api.ledger.LedgerEntryType;
import com.ledgerflow.api.security.AuthenticatedUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/wallets")
@Tag(name = "Wallets", description = "Wallet balance and transaction history")
@SecurityRequirement(name = "bearerAuth")
public class WalletController {

    private final WalletService walletService;

    public WalletController(WalletService walletService) {
        this.walletService = walletService;
    }

    @GetMapping("/me")
    @Operation(summary = "Get current wallet", description = "Returns the authenticated user's wallet balance and details.")
    public WalletResponse me(@Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedUser user) {
        return walletService.getMyWallet(user.id());
    }

    @GetMapping("/transactions")
    @Operation(
            summary = "Get wallet transaction history",
            description = "Returns paginated double-entry ledger transactions for the authenticated user's wallet (newest first). Page size is capped."
    )
    public Page<WalletTransactionResponse> transactions(
            @Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedUser user,
            @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable,
            @RequestParam(required = false) Integer size,
            @RequestParam(required = false) LedgerEntryType type) {
        return walletService.getMyTransactions(user.id(), pageable, size, type);
    }

    @GetMapping("/reconcile")
    @Operation(
            summary = "Reconcile wallet balance",
            description = "Recomputes the wallet balance from immutable ledger entries and compares it with the stored balance."
    )
    public ReconciliationResponse reconcile(
            @Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedUser user) {
        return walletService.reconcile(user.id());
    }
}
