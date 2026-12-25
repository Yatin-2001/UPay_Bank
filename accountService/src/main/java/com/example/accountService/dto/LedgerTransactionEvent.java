package com.example.accountService.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.*;
import java.math.BigDecimal;

@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
@JsonIgnoreProperties(ignoreUnknown = true)
public class LedgerTransactionEvent {
    private String txnId;
    private String idemKey;
    private String fromUserId;
    private String toUserId;
    private BigDecimal amount;
    private String currency;
    private String type; // DEBIT, CREDIT, TRANSFER
}