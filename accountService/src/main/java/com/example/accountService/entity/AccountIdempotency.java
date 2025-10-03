package com.example.accountService.entity;

import jakarta.persistence.*;
import lombok.*;
import java.time.Instant;

@Entity
@Table(name = "account_idempotency")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class AccountIdempotency {
    @Id
    private String idemKey;

    @Column(updatable = false, insertable = false)
    private Instant createdAt;
}
