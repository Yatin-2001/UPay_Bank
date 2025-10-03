package com.example.ledgerService.repository;

import com.example.ledgerService.entity.LedgerEntry;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface LedgerEntryRepository extends JpaRepository<LedgerEntry, String> {
    List<LedgerEntry> findByFromAccountOrToAccount(String fromAccount, String toAccount);
}

