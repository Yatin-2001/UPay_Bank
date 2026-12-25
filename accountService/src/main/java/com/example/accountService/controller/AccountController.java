package com.example.accountService.controller;

import com.example.accountService.dto.AccountResponse;
import com.example.accountService.dto.CreateAccountRequest;
import com.example.accountService.service.AccountService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;

@RestController
@RequestMapping("/api/accounts")
@RequiredArgsConstructor
public class AccountController {

    private final AccountService accountService;

    @GetMapping("/me")
    public AccountResponse getAccount(@RequestHeader("X-User-Id") String userId) {
        return accountService.getAccountByUser(userId);
    }

    @PostMapping
    public ResponseEntity<AccountResponse> createAccount(
            @RequestHeader("X-User-Id") String userId,
            @RequestBody(required = false) CreateAccountRequest req) {
        String currency = (req != null && req.getCurrency() != null)
                ? req.getCurrency().toUpperCase()
                : "INR";
        BigDecimal initialBalance = (req != null && req.getInitialBalance() != null)
                ? req.getInitialBalance()
                : BigDecimal.ZERO;
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(accountService.createAccount(userId, currency, initialBalance));
    }
}