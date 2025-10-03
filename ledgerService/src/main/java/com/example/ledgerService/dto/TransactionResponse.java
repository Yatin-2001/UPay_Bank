package com.example.ledgerService.dto;

import lombok.*;

@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class TransactionResponse {
    private String txnId;
    private String status;
    private String message;
}
