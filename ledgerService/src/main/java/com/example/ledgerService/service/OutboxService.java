package com.example.ledgerService.service;

import com.example.ledgerService.entity.OutboxEvent;
import com.example.ledgerService.repository.OutboxRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;

@Service
@RequiredArgsConstructor
public class OutboxService {

    private final OutboxRepository outboxRepository;

    @Transactional
    public OutboxEvent saveEvent(OutboxEvent event) {
        return outboxRepository.save(event);
    }

    @Transactional(readOnly = true)
    public Optional<OutboxEvent> findById(String id) {
        return outboxRepository.findById(id);
    }
}
