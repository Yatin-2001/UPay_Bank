package com.example.ledgerService.repository;

import com.example.ledgerService.entity.OutboxEvent;
import com.example.ledgerService.entity.OutboxEvent.OutboxStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface OutboxRepository extends JpaRepository<OutboxEvent, String> {
    List<OutboxEvent> findTop100ByStatusOrderByCreatedAtAsc(OutboxStatus status);
    List<OutboxEvent> findByAggregateId(String aggregateId);
}
