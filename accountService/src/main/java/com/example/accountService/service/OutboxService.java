package com.example.accountService.service;

import com.example.accountService.entity.OutboxEvent;
import com.example.accountService.repository.OutboxRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class OutboxService {
    private final OutboxRepository outboxRepository;
    private final ProducerService producerService;

    private static final int MAX_RETRIES = 5;

    // Retry failed or pending events every 30s
    @Scheduled(fixedDelay = 30000)
    public void retryPendingEvents() {
        List<OutboxEvent> events = outboxRepository.findAll().stream()
                .filter(e -> e.getStatus() == OutboxEvent.Status.PENDING || e.getStatus() == OutboxEvent.Status.FAILED)
                .toList();

        for (OutboxEvent event : events) {
            try {
                producerService.publish(event, "ledger-results");
                event.setRetryCount(event.getRetryCount() + 1);
                event.setLastAttempt(Instant.now());

                if (event.getRetryCount() > MAX_RETRIES && event.getStatus() != OutboxEvent.Status.PUBLISHED) {
                    log.warn("Moving event {} to DLQ after {} retries", event.getId(), event.getRetryCount());
                    event.setStatus(OutboxEvent.Status.DLQ);
                }

                outboxRepository.save(event);
            } catch (Exception e) {
                log.error("Retry failed for event {}", event.getId(), e);
            }
        }
    }

    // Cleanup published events older than 24h
    @Scheduled(fixedDelay = 86400000)
    public void cleanupPublishedEvents() {
        List<OutboxEvent> events = outboxRepository.findAll().stream()
                .filter(e -> e.getStatus() == OutboxEvent.Status.PUBLISHED
                        && e.getLastAttempt() != null
                        && e.getLastAttempt().isBefore(Instant.now().minusSeconds(86400)))
                .toList();

        outboxRepository.deleteAll(events);
        log.info("Cleaned up {} published outbox events", events.size());
    }
}
