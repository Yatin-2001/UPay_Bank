package com.example.ledgerService.dto;

import lombok.*;

@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class AccountStatusMessage {
    private String txnId;
    private String idemKey;
    private String status; // SUCCESS or FAILURE
    private String reason; // optional
}
