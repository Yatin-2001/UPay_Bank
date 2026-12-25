package com.example.ledgerService.service;

import com.example.ledgerService.dto.TransactionRequest;
import com.example.ledgerService.dto.TransactionResponse;
import com.example.ledgerService.entity.*;
import com.example.ledgerService.repository.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import java.math.BigDecimal;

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
    public TransactionResponse createTransaction(String userId, String clientIdemKey, TransactionRequest request) {
        // 1. Input validation
        if (request.getAmount() == null || request.getAmount().compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("Amount must be greater than zero");
        }
        if (request.getCurrency() == null || request.getCurrency().length() != 3) {
            throw new IllegalArgumentException("Currency must be a valid 3-letter ISO code (e.g., INR, USD)");
        }
        if (request.getType() == null) {
            throw new IllegalArgumentException("Transaction type is required (CREDIT, DEBIT, TRANSFER)");
        }

        LedgerEntry.EntryType entryType;
        try {
            entryType = LedgerEntry.EntryType.valueOf(request.getType().toUpperCase());
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException("Invalid transaction type. Allowed: CREDIT, DEBIT, TRANSFER");
        }

        if (entryType == LedgerEntry.EntryType.TRANSFER) {
            if (request.getToUser() == null || request.getToUser().isBlank()) {
                throw new IllegalArgumentException("toUser is required for TRANSFER");
            }
            if (userId.equals(request.getToUser())) {
                throw new IllegalArgumentException("Cannot transfer to the same user");
            }
        }

        // 2. Idempotency check (client header if provided, else generated UUID)
        String idemKey = (clientIdemKey != null && !clientIdemKey.isBlank())
                ? clientIdemKey.trim()
                : UUID.randomUUID().toString();

        String createKey = "create:" + idemKey;
        if (idemRepo.existsById(createKey)) {
            return TransactionResponse.builder()
                    .txnId(null)
                    .status("DUPLICATE")
                    .message("Duplicate transaction ignored for Idempotency-Key: " + idemKey)
                    .build();
        }
        idemRepo.save(IdempotencyKey.builder().idemKey(createKey).build());

        // 3. Persist Ledger Entry (PENDING)
        String txnId = UUID.randomUUID().toString();
        LedgerEntry ledgerEntry = LedgerEntry.builder()
                .id(txnId)
                .fromAccount(userId)
                .toAccount(request.getToUser())
                .amount(request.getAmount())
                .currency(request.getCurrency().toUpperCase())
                .entryType(entryType)
                .txnProcessed(LedgerEntry.TransactionStatus.PENDING)
                .build();
        ledgerRepo.save(ledgerEntry);

        // 4. Persist Outbox Event atomically in the same DB transaction
        try {
            var payloadMap = new java.util.HashMap<String, Object>();
            payloadMap.put("txnId", txnId);
            payloadMap.put("idemKey", idemKey);
            payloadMap.put("fromUserId", userId);
            payloadMap.put("toUserId", request.getToUser());
            payloadMap.put("amount", request.getAmount());
            payloadMap.put("currency", request.getCurrency().toUpperCase());
            payloadMap.put("type", entryType.name());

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
