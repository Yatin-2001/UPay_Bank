package com.example.ledgerService.service;

import com.example.ledgerService.dto.AccountStatusMessage;
import com.example.ledgerService.entity.IdempotencyKey;
import com.example.ledgerService.entity.LedgerEntry;
import com.example.ledgerService.entity.OutboxEvent;
import com.example.ledgerService.repository.IdempotencyRepository;
import com.example.ledgerService.repository.LedgerEntryRepository;
import com.example.ledgerService.repository.OutboxRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class AccountStatusConsumer {

    private final ObjectMapper objectMapper;
    private final IdempotencyRepository idemRepo;
    private final LedgerEntryRepository ledgerRepo;
    private final OutboxRepository outboxRepo;

    /**
     * Consumes account -> ledger status messages.
     * Uses a response idempotency key to avoid processing the same response multiple times.
     */
    @KafkaListener(topics = "account.transaction.status", groupId = "ledger-service")
    @Transactional
    public void consume(ConsumerRecord<String, String> record) {
        try {
            AccountStatusMessage msg = objectMapper.readValue(record.value(), AccountStatusMessage.class);
            String respKey = "resp:" + msg.getIdemKey();

            // Idempotency: skip if we've already processed this response
            if (idemRepo.existsById(respKey)) {
                log.info("Already processed account response for idemKey {}", msg.getIdemKey());
                return;
            }

            // find ledger entry by txnId
            LedgerEntry entry = ledgerRepo.findById(msg.getTxnId())
                    .orElseThrow(() -> new RuntimeException("Ledger txn not found: " + msg.getTxnId()));

            if (entry.getTxnProcessed() != LedgerEntry.TransactionStatus.PENDING) {
                log.info("Ledger txn {} already in terminal state {}, skipping", entry.getId(), entry.getTxnProcessed());
                return;
            }

            if ("SUCCESS".equalsIgnoreCase(msg.getStatus())) {
                entry.setTxnProcessed(LedgerEntry.TransactionStatus.PROCESSED);
            } else {
                entry.setTxnProcessed(LedgerEntry.TransactionStatus.FAILED);
                entry.setFailedReason(msg.getReason());
            }
            ledgerRepo.save(entry);

            // remove the outbox events for this txn (clean up)
            List<OutboxEvent> events = outboxRepo.findByAggregateId(msg.getTxnId());
            if (!events.isEmpty()) {
                outboxRepo.deleteAll(events);
                log.info("Deleted {} outbox events for txn {}", events.size(), msg.getTxnId());
            }

            // mark response idempotency so duplicates are ignored
            idemRepo.save(IdempotencyKey.builder().idemKey(respKey).build());

        } catch (Exception ex) {
            log.error("Error processing account status message", ex);
            // If you want, rethrow so Kafka's retry / DLQ mechanism can handle it
            throw new RuntimeException(ex);
        }
    }
}
