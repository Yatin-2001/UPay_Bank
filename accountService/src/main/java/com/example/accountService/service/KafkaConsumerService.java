package com.example.accountService.service;

import com.example.accountService.dto.LedgerTransactionEvent;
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
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class KafkaConsumerService {

    private final AccountRepository accountRepository;
    private final AccountIdempotencyRepository idempotencyRepository;
    private final OutboxRepository outboxRepository;

    @KafkaListener(topics = "ledger.transaction.created", groupId = "account-service")
    @Transactional
    public void consumeLedgerMessage(String message) {
        LedgerTransactionEvent payload = JsonUtil.fromJson(message, LedgerTransactionEvent.class);
        String idemKey = payload.getIdemKey() != null ? payload.getIdemKey() : payload.getTxnId();

        if (idempotencyRepository.existsById(idemKey)) {
            log.warn("Duplicate txn {} (idemKey={}) ignored", payload.getTxnId(), idemKey);
            return;
        }

        idempotencyRepository.save(AccountIdempotency.builder().idemKey(idemKey).build());

        TransactionResultEvent result;
        String aggregateId = payload.getFromUserId();

        try {
            if (payload.getAmount() == null || payload.getAmount().compareTo(BigDecimal.ZERO) <= 0) {
                throw new BusinessValidationException("Amount must be positive");
            }

            switch (payload.getType().toUpperCase()) {
                case "CREDIT" -> aggregateId = processCredit(payload);
                case "DEBIT" -> aggregateId = processDebit(payload);
                case "TRANSFER" -> aggregateId = processTransfer(payload);
                default -> throw new BusinessValidationException("Unsupported transaction type: " + payload.getType());
            }

            result = TransactionResultEvent.builder()
                    .txnId(payload.getTxnId())
                    .idemKey(idemKey)
                    .status("SUCCESS")
                    .build();

        } catch (BusinessValidationException ex) {
            log.warn("Business validation failed for txn {}: {}", payload.getTxnId(), ex.getMessage());
            result = TransactionResultEvent.builder()
                    .txnId(payload.getTxnId())
                    .idemKey(idemKey)
                    .status("FAILURE")
                    .reason(ex.getMessage())
                    .build();
        }
        // System/DB exceptions intentionally propagate to roll back the TX and trigger Kafka retries -> DLQ

        OutboxEvent outbox = OutboxEvent.builder()
                .id(UUID.randomUUID().toString())
                .aggregateType("ACCOUNT")
                .aggregateId(aggregateId)
                .eventType("TRANSACTION_RESULT")
                .payload(JsonUtil.toJson(result))
                .status(OutboxEvent.Status.PENDING)
                .retryCount(0)
                .build();

        outboxRepository.save(outbox);
        log.info("Processed txn {} with status {}", payload.getTxnId(), result.getStatus());
    }

    private String processCredit(LedgerTransactionEvent payload) {
        Account acc = accountRepository.findByUserIdForUpdate(payload.getFromUserId())
                .orElseThrow(() -> new BusinessValidationException("Account not found"));
        validateCurrency(acc, payload.getCurrency());
        acc.setBalance(acc.getBalance().add(payload.getAmount()));
        accountRepository.save(acc);
        return acc.getId();
    }

    private String processDebit(LedgerTransactionEvent payload) {
        Account acc = accountRepository.findByUserIdForUpdate(payload.getFromUserId())
                .orElseThrow(() -> new BusinessValidationException("Account not found"));
        validateCurrency(acc, payload.getCurrency());
        validateSufficientFunds(acc, payload.getAmount());
        acc.setBalance(acc.getBalance().subtract(payload.getAmount()));
        accountRepository.save(acc);
        return acc.getId();
    }

    private String processTransfer(LedgerTransactionEvent payload) {
        String fromId = payload.getFromUserId();
        String toId = payload.getToUserId();
        if (toId == null || toId.isBlank() || fromId.equals(toId)) {
            throw new BusinessValidationException("Invalid destination user for transfer");
        }

        // Deterministic lock ordering prevents A->B and B->A deadlocks
        String firstLock = fromId.compareTo(toId) < 0 ? fromId : toId;
        String secondLock = fromId.compareTo(toId) < 0 ? toId : fromId;

        Account firstAcc = accountRepository.findByUserIdForUpdate(firstLock)
                .orElseThrow(() -> new BusinessValidationException("Account not found: " + firstLock));
        Account secondAcc = accountRepository.findByUserIdForUpdate(secondLock)
                .orElseThrow(() -> new BusinessValidationException("Account not found: " + secondLock));

        Account fromAcc = fromId.equals(firstLock) ? firstAcc : secondAcc;
        Account toAcc = toId.equals(firstLock) ? firstAcc : secondAcc;

        validateCurrency(fromAcc, payload.getCurrency());
        validateCurrency(toAcc, payload.getCurrency());
        validateSufficientFunds(fromAcc, payload.getAmount());

        fromAcc.setBalance(fromAcc.getBalance().subtract(payload.getAmount()));
        toAcc.setBalance(toAcc.getBalance().add(payload.getAmount()));
        accountRepository.save(fromAcc);
        accountRepository.save(toAcc);
        return fromAcc.getId();
    }

    private void validateCurrency(Account acc, String currency) {
        if (!acc.getCurrency().equalsIgnoreCase(currency)) {
            throw new BusinessValidationException("Currency mismatch: account is " + acc.getCurrency());
        }
    }

    private void validateSufficientFunds(Account acc, BigDecimal amount) {
        BigDecimal available = acc.getBalance().subtract(acc.getReserved());
        if (available.compareTo(amount) < 0) {
            throw new BusinessValidationException("Insufficient funds");
        }
    }

    public static class BusinessValidationException extends RuntimeException {
        public BusinessValidationException(String message) { super(message); }
    }
}