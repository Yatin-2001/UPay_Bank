package com.example.accountService.entity;

import jakarta.persistence.*;
import lombok.*;
import java.time.Instant;

@Entity
@Table(name = "outbox")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class OutboxEvent {

    @Id
    private String id;

    @Column(nullable = false)
    private String aggregateType;

    @Column(nullable = false)
    private String aggregateId;

    @Column(nullable = false)
    private String eventType;

    @Column(columnDefinition = "json", nullable = false)
    private String payload;

    @Builder.Default
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Status status = Status.PENDING;

    @Builder.Default
    @Column(nullable = false)
    private int retryCount = 0;

    private Instant lastAttempt;

    @Column(updatable = false, insertable = false)
    private Instant createdAt;

    @Column(updatable = false, insertable = false)
    private Instant updatedAt;

    public enum Status {
        PENDING, PUBLISHED, FAILED, DLQ
    }
}
