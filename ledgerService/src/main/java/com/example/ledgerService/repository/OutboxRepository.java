package com.example.ledgerService.repository;

import com.example.ledgerService.entity.OutboxEvent;
import com.example.ledgerService.entity.OutboxEvent.OutboxStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import org.springframework.data.jpa.repository.Query;

public interface OutboxRepository extends JpaRepository<OutboxEvent, String> {
    List<OutboxEvent> findTop100ByStatusOrderByCreatedAtAsc(OutboxStatus status);
    List<OutboxEvent> findByAggregateId(String aggregateId);

    @Query(value = "SELECT * FROM outbox WHERE status IN ('PENDING', 'FAILED') ORDER BY created_at ASC LIMIT 20 FOR UPDATE SKIP LOCKED", nativeQuery = true)
    List<OutboxEvent> findBatchForPublishing();

}
