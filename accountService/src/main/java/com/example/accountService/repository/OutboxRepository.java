package com.example.accountService.repository;

import com.example.accountService.entity.OutboxEvent;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;

public interface OutboxRepository extends JpaRepository<OutboxEvent, String> {

    @Query(value = "SELECT * FROM outbox WHERE status IN ('PENDING', 'FAILED') ORDER BY created_at ASC LIMIT 20 FOR UPDATE SKIP LOCKED", nativeQuery = true)
    List<OutboxEvent> findBatchForPublishing();
}