package com.example.ledgerService.controller;

import com.example.ledgerService.dto.TransactionRequest;
import com.example.ledgerService.dto.TransactionResponse;
import com.example.ledgerService.service.LedgerService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import com.example.ledgerService.entity.LedgerEntry;

import java.util.List;

@RestController
@RequestMapping("/api/ledger")
@RequiredArgsConstructor
public class LedgerController {

    private final LedgerService ledgerService;

    @PostMapping("/transactions")
    public TransactionResponse createTransaction(
            @RequestHeader("X-User-Id") String userId,
            @RequestBody TransactionRequest request) {
        return ledgerService.createTransaction(userId, request);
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
