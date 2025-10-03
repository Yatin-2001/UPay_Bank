package com.example.accountService.dto;

import lombok.*;
import java.math.BigDecimal;

@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class AccountResponse {
    private String accountNumber;
    private String currency;
    private BigDecimal balance;
    private BigDecimal reserved;
}
