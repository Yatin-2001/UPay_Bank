package com.example.ledgerService.dto;

import lombok.*;

import java.math.BigDecimal;

@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class TransactionRequest {
    private String type;         // CREDIT, DEBIT, TRANSFER
    private BigDecimal amount;
    private String currency;
    private String toUser;       // required only for TRANSFER
}
