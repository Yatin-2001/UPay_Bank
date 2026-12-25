package com.example.ledgerService.entity;

import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.Instant;

@Entity
@Table(name = "ledger_entries")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class LedgerEntry {

    @Id
    private String id;  // UUID

    @Column(name = "from_account")
    private String fromAccount;

    @Column(name = "to_account")
    private String toAccount;

    @Column(nullable = false)
    private BigDecimal amount;

    @Column(nullable = false, length = 3)
    private String currency;

    @Enumerated(EnumType.STRING)
    @Column(name = "entry_type", nullable = false)
    private EntryType entryType;

    @Column(name = "posted_at", updatable = false, insertable = false)
    private Instant postedAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "txn_processed", nullable = false)
    @Builder.Default
    private TransactionStatus txnProcessed = TransactionStatus.PENDING;

    @Column(name = "failed_reason")
    private String failedReason;

    public enum EntryType { DEBIT, CREDIT, TRANSFER }
    public enum TransactionStatus { PROCESSED, FAILED, PENDING }
}