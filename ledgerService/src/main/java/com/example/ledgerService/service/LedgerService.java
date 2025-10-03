package com.example.ledgerService.service;

import com.example.ledgerService.dto.TransactionRequest;
import com.example.ledgerService.dto.TransactionResponse;
import com.example.ledgerService.entity.*;
import com.example.ledgerService.repository.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.UUID;

@Service
@RequiredArgsConstructor
public class LedgerService {

    private final LedgerEntryRepository ledgerRepo;
    private final OutboxRepository outboxRepo;
    private final IdempotencyRepository idemRepo;
    private final ObjectMapper objectMapper;

    /**
     * Create transaction: ledger entry + outbox event must be created atomically.
     * Controller DTO (TransactionRequest) does not include any idempotency key; we generate it here.
     */
    @Transactional
    public TransactionResponse createTransaction(String userId, TransactionRequest request) {
        // generate an internal idempotency key for this transaction (used for ledger<->account flow)
        String idemKey = UUID.randomUUID().toString();

        // Register a creation marker to avoid re-processing creation if you later
        // choose to use the same idemKey fingerprint approach across retries.
        // We store with prefix to separate creation keys from response keys.
        String createKey = "create:" + idemKey;
        if (idemRepo.existsById(createKey)) {
            // should be rare (only if we generated and saved twice somehow)
            return TransactionResponse.builder()
                    .txnId(null)
                    .status("DUPLICATE")
                    .message("Duplicate transaction ignored")
                    .build();
        }
        idemRepo.save(IdempotencyKey.builder().idemKey(createKey).build());

        // create ledger entry
        String txnId = UUID.randomUUID().toString();
        LedgerEntry ledgerEntry = LedgerEntry.builder()
                .id(txnId)
                .fromAccount(userId)
                .toAccount(request.getToUser())
                .amount(request.getAmount())
                .currency(request.getCurrency())
                .entryType(LedgerEntry.EntryType.valueOf(request.getType().toUpperCase()))
                .txnProcessed(LedgerEntry.TransactionStatus.PENDING)
                .build();
        ledgerRepo.save(ledgerEntry);

        // Create outbox payload (include idemKey and txnId so Account knows what to use/send back)
        try {
            var payloadMap = new java.util.HashMap<String, Object>();
            payloadMap.put("txnId", txnId);
            payloadMap.put("fromAccount", userId);
            payloadMap.put("toUser", request.getToUser());
            payloadMap.put("amount", request.getAmount());
            payloadMap.put("currency", request.getCurrency());
            payloadMap.put("type", request.getType());
            payloadMap.put("idemKey", idemKey);

            String payloadJson = objectMapper.writeValueAsString(payloadMap);

            OutboxEvent event = OutboxEvent.builder()
                    .id(UUID.randomUUID().toString())
                    .aggregateType("LEDGER")
                    .aggregateId(txnId)
                    .eventType("TRANSACTION_CREATED")
                    .payload(payloadJson)
                    .status(OutboxEvent.OutboxStatus.PENDING)
                    .retryCount(0)
                    .build();
            outboxRepo.save(event);
        } catch (Exception e) {
            throw new RuntimeException("Failed to create outbox event", e);
        }

        return TransactionResponse.builder()
                .txnId(txnId)
                .status("PENDING")
                .message("Transaction created and queued for processing")
                .build();
    }

    public LedgerEntry getTransactionById(String txnId) {
        return ledgerRepo.findById(txnId)
                .orElseThrow(() -> new RuntimeException("Transaction not found"));
    }

    public java.util.List<LedgerEntry> getTransactionsForUser(String userId) {
        return ledgerRepo.findByFromAccountOrToAccount(userId, userId);
    }
}
