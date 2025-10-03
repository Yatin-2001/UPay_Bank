package com.example.accountService.controller;

import com.example.accountService.dto.AccountResponse;
import com.example.accountService.service.AccountService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/accounts")
@RequiredArgsConstructor
public class AccountController {
    private final AccountService accountService;

    @GetMapping("/me")
    public AccountResponse getAccount(@RequestHeader("X-User-Id") String userId) {
        return accountService.getAccountByUser(userId);
    }
}
