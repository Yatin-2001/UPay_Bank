package com.example.accountService.service;

import com.example.accountService.dto.TransactionResultEvent;
import com.example.accountService.entity.Account;
import com.example.accountService.entity.AccountIdempotency;
import com.example.accountService.entity.OutboxEvent;
import com.example.accountService.repository.AccountIdempotencyRepository;
import com.example.accountService.repository.AccountRepository;
import com.example.accountService.repository.OutboxRepository;
import com.example.accountService.util.JsonUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Service;

import java.util.UUID;
import java.util.Optional;

@Slf4j
@Service
@RequiredArgsConstructor
public class KafkaConsumerService {
    private final AccountRepository accountRepository;
    private final AccountIdempotencyRepository idempotencyRepository;
    private final OutboxRepository outboxRepository;

    @KafkaListener(topics = "ledger-transactions", groupId = "account-service")
    public void consumeLedgerMessage(String message) {
        log.info("Received ledger message: {}", message);

        try {
            TransactionResultEvent payload = JsonUtil.fromJson(message, TransactionResultEvent.class);

            // Idempotency check
            Optional<AccountIdempotency> existing = idempotencyRepository.findById(payload.getTxnId());
            if (existing.isPresent()) {
                log.warn("Duplicate txn {} ignored", payload.getTxnId());
                return;
            }

            // Save idempotency key
            idempotencyRepository.save(AccountIdempotency.builder()
                    .idemKey(payload.getTxnId())
                    .build());

            // Fetch account and apply changes (simplified for demo)
            Account acc = accountRepository.findByUserId("dummy") // TODO: adapt based on payload
                    .orElseThrow(() -> new RuntimeException("Account not found"));

            // Business logic (credit/debit/reserve)
            // For now assume success
            TransactionResultEvent event = TransactionResultEvent.builder()
                    .txnId(payload.getTxnId())
                    .status("SUCCESS")
                    .build();

            // Save to outbox
            OutboxEvent outbox = OutboxEvent.builder()
                    .id(UUID.randomUUID().toString())
                    .aggregateType("Account")
                    .aggregateId(acc.getId())
                    .eventType("TransactionResult")
                    .payload(JsonUtil.toJson(event))
                    .status(OutboxEvent.Status.PENDING)
                    .build();

            outboxRepository.save(outbox);
            log.info("Outbox event saved for txn {}", payload.getTxnId());

        } catch (Exception e) {
            log.error("Failed to process ledger message", e);
            // TODO: optionally DLQ topic
        }
    }
}
