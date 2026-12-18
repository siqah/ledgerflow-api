package com.ledgerflow.api.ledger;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.util.UUID;

public interface LedgerEntryRepository extends JpaRepository<LedgerEntry, UUID> {

    @EntityGraph(attributePaths = {"transfer"})
    Page<LedgerEntry> findByWalletIdOrderByCreatedAtDesc(UUID walletId, Pageable pageable);

    @EntityGraph(attributePaths = {"transfer"})
    Page<LedgerEntry> findByWalletIdAndEntryTypeOrderByCreatedAtDesc(UUID walletId,
                                                                     LedgerEntryType entryType,
                                                                     Pageable pageable);

    long countByWalletId(UUID walletId);

    @Query("""
            select sum(e.amount)
            from LedgerEntry e
            where e.wallet.id = :walletId and e.entryType = :entryType
            """)
    BigDecimal sumAmountByWalletAndType(@Param("walletId") UUID walletId,
                                        @Param("entryType") LedgerEntryType entryType);
}
