package com.example.ledgerService.service;

import com.example.ledgerService.entity.OutboxEvent;
import com.example.ledgerService.repository.OutboxRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import org.springframework.transaction.annotation.Transactional;
import java.util.concurrent.TimeUnit;

import java.time.LocalDateTime;
import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class OutboxPublisher {

    private final OutboxRepository outboxRepository;
    private final KafkaTemplate<String, String> kafkaTemplate;
    private static final int MAX_RETRIES = 5;

    @Transactional
    @Scheduled(fixedDelay = 2000)
    public void publishPendingEvents() {
        // pick PENDING and FAILED events (retry)
        List<OutboxEvent> pending = outboxRepository.findTop100ByStatusOrderByCreatedAtAsc(OutboxEvent.OutboxStatus.PENDING);
        List<OutboxEvent> failed = outboxRepository.findTop100ByStatusOrderByCreatedAtAsc(OutboxEvent.OutboxStatus.FAILED);
        List<OutboxEvent> events = new java.util.ArrayList<>();
        events.addAll(pending);
        events.addAll(failed);

        for (OutboxEvent event : events) {
            try {
                // For ledger -> account flow, we'll publish to "ledger.transaction.created" topic
                kafkaTemplate.send("ledger.transaction.created", event.getAggregateId(), event.getPayload()).get(5, TimeUnit.SECONDS);

                event.setStatus(OutboxEvent.OutboxStatus.PUBLISHED);
                event.setLastAttempt(LocalDateTime.now());
                log.info("Published outbox event {}", event.getId());
            } catch (Exception ex) {
                log.error("Failed to publish event {}: {}", event.getId(), ex.getMessage());
                event.setRetryCount(event.getRetryCount() + 1);
                event.setLastAttempt(LocalDateTime.now());
                if (event.getRetryCount() >= MAX_RETRIES) {
                    event.setStatus(OutboxEvent.OutboxStatus.DLQ);
                    log.warn("Event {} moved to DLQ after {} retries", event.getId(), event.getRetryCount());
                } else {
                    event.setStatus(OutboxEvent.OutboxStatus.FAILED);
                }
            }
            outboxRepository.save(event);
        }
    }

    /**
     * Cleanup published events older than 2 days.
     * Runs every day at midnight.
     */
    @Scheduled(cron = "0 0 0 * * ?")
    public void cleanupPublishedEvents() {
        LocalDateTime cutoff = LocalDateTime.now().minusDays(2);
        List<OutboxEvent> oldEvents = outboxRepository.findAll()
                .stream()
                .filter(e -> e.getStatus() == OutboxEvent.OutboxStatus.PUBLISHED
                        && e.getUpdatedAt().isBefore(cutoff))
                .toList();

        if (!oldEvents.isEmpty()) {
            outboxRepository.deleteAll(oldEvents);
            log.info("Cleaned up {} old published outbox events", oldEvents.size());
        }
    }
}
