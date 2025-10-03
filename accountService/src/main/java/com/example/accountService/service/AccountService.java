package com.example.accountService.service;

import com.example.accountService.dto.AccountResponse;
import com.example.accountService.entity.Account;
import com.example.accountService.repository.AccountRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class AccountService {
    private final AccountRepository accountRepository;

    public AccountResponse getAccountByUser(String userId) {
        Account acc = accountRepository.findByUserId(userId)
                .orElseThrow(() -> new RuntimeException("Account not found"));
        return AccountResponse.builder()
                .accountNumber(acc.getAccountNumber())
                .currency(acc.getCurrency())
                .balance(acc.getBalance())
                .reserved(acc.getReserved())
                .build();
    }
}
