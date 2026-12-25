package com.example.accountService.dto;

import lombok.*;

@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class TransactionResultEvent {
    private String txnId;
    private String idemKey;
    private String status; // SUCCESS / FAILURE
    private String reason;
}