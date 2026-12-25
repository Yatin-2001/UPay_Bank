package com.example.accountService.service;

import com.example.accountService.dto.AccountResponse;
import com.example.accountService.entity.Account;
import com.example.accountService.repository.AccountRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.security.SecureRandom;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class AccountService {

    private static final SecureRandom RANDOM = new SecureRandom();
    private final AccountRepository accountRepository;

    @Transactional(readOnly = true)
    public AccountResponse getAccountByUser(String userId) {
        Account acc = accountRepository.findByUserId(userId)
                .orElseThrow(() -> new IllegalArgumentException("Account not found for user: " + userId));
        return toResponse(acc);
    }

    @Transactional
    public AccountResponse createAccount(String userId, String currency, BigDecimal initialBalance) {
        if (accountRepository.existsByUserId(userId)) {
            throw new IllegalStateException("Account already exists for user: " + userId);
        }
        if (initialBalance.compareTo(BigDecimal.ZERO) < 0) {
            throw new IllegalArgumentException("Initial balance cannot be negative");
        }

        Account account = Account.builder()
                .id(UUID.randomUUID().toString())
                .userId(userId)
                .accountNumber(generateAccountNumber())
                .currency(currency.toUpperCase())
                .balance(initialBalance)
                .reserved(BigDecimal.ZERO)
                .build();

        Account saved = accountRepository.save(account);
        return toResponse(saved);
    }

    private String generateAccountNumber() {
        long num = 100_000_000_000L + (Math.abs(RANDOM.nextLong()) % 900_000_000_000L);
        return "UPAY" + num; // 16 chars, fits varchar(20)
    }

    private AccountResponse toResponse(Account acc) {
        return AccountResponse.builder()
                .accountNumber(acc.getAccountNumber())
                .currency(acc.getCurrency())
                .balance(acc.getBalance())
                .reserved(acc.getReserved())
                .build();
    }
}