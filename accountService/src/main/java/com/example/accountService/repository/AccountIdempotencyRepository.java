package com.example.accountService.repository;

import com.example.accountService.entity.AccountIdempotency;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AccountIdempotencyRepository extends JpaRepository<AccountIdempotency, String> {

}
