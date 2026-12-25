package com.example.ledgerService.controller;

import com.example.ledgerService.dto.TransactionRequest;
import com.example.ledgerService.dto.TransactionResponse;
import com.example.ledgerService.service.LedgerService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import com.example.ledgerService.entity.LedgerEntry;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.util.List;

@RestController
@RequestMapping("/api/ledger")
@RequiredArgsConstructor
public class LedgerController {

    private final LedgerService ledgerService;

    @PostMapping("/transactions")
    public ResponseEntity<TransactionResponse> createTransaction(
            @RequestHeader("X-User-Id") String userId,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @Valid @RequestBody TransactionRequest request) {
        TransactionResponse response = ledgerService.createTransaction(userId, idempotencyKey, request);
        HttpStatus status = "DUPLICATE".equals(response.getStatus()) ? HttpStatus.OK : HttpStatus.ACCEPTED;
        return ResponseEntity.status(status).body(response);
    }

    @GetMapping("/transactions/{txnId}")
    public LedgerEntry getTransaction(@PathVariable String txnId) {
        return ledgerService.getTransactionById(txnId);
    }

    @GetMapping("/transactions/user/{userId}")
    public List<LedgerEntry> getUserTransactions(@PathVariable String userId) {
        return ledgerService.getTransactionsForUser(userId);
    }

}
