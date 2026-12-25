package com.example.ledgerService.entity;

import jakarta.persistence.*;
import lombok.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "ledger_idempotency")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class IdempotencyKey {

    @Id
    @Column(name = "idem_key", nullable = false, length = 128)
    private String idemKey;

    @Column(name = "created_at", nullable = false,
            columnDefinition = "timestamp default current_timestamp")
    @Builder.Default
    private LocalDateTime createdAt = LocalDateTime.now();
}
