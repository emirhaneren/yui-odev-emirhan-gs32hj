package com.financial.repository;

import com.financial.entity.FinancialTransaction;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface TransactionRepository
        extends JpaRepository<FinancialTransaction, UUID> {

    Optional<FinancialTransaction> findByTransactionNo(String transactionNo);

    boolean existsByTransactionNo(String transactionNo);
}