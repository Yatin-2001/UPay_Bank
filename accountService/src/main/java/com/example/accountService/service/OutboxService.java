package com.example.accountService.service;

import com.example.accountService.entity.OutboxEvent;
import com.example.accountService.repository.OutboxRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class OutboxService {

    private final OutboxRepository outboxRepository;
    private final ProducerService producerService;

    private static final int MAX_RETRIES = 5;

    @Scheduled(fixedDelay = 2000)
    @Transactional
    public void retryPendingEvents() {
        List<OutboxEvent> events = outboxRepository.findBatchForPublishing();

        for (OutboxEvent event : events) {
            event.setLastAttempt(Instant.now());
            producerService.publish(event, "account.transaction.status");

            if (event.getStatus() == OutboxEvent.Status.FAILED) {
                event.setRetryCount(event.getRetryCount() + 1);
                if (event.getRetryCount() >= MAX_RETRIES) {
                    log.warn("Moving event {} to DLQ after {} retries", event.getId(), event.getRetryCount());
                    event.setStatus(OutboxEvent.Status.DLQ);
                }
                outboxRepository.save(event);
            }
        }
    }

    @Scheduled(fixedDelay = 86400000)
    public void cleanupPublishedEvents() {
        List<OutboxEvent> events = outboxRepository.findAll().stream()
                .filter(e -> e.getStatus() == OutboxEvent.Status.PUBLISHED
                        && e.getLastAttempt() != null
                        && e.getLastAttempt().isBefore(Instant.now().minusSeconds(86400)))
                .toList();

        if (!events.isEmpty()) {
            outboxRepository.deleteAll(events);
            log.info("Cleaned up {} published outbox events", events.size());
        }
    }
}