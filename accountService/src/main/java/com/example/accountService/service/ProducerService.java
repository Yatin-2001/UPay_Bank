package com.example.accountService.service;

import com.example.accountService.entity.OutboxEvent;
import com.example.accountService.repository.OutboxRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Service;
import java.util.concurrent.TimeUnit;

@Slf4j
@Service
@RequiredArgsConstructor
public class ProducerService {
    private final KafkaTemplate<String, String> kafkaTemplate;
    private final OutboxRepository outboxRepository;

    public void publish(OutboxEvent event, String topic) {
        try {
            kafkaTemplate.send(topic, event.getAggregateId(), event.getPayload()).get(5, TimeUnit.SECONDS);
            event.setStatus(OutboxEvent.Status.PUBLISHED);
        } catch (Exception ex) {
            log.error("Failed to publish event", ex);
            event.setStatus(OutboxEvent.Status.FAILED);
        }
        outboxRepository.save(event);
    }

}
