package com.financial.repository;

import com.financial.entity.Account;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface AccountRepository extends JpaRepository<Account, UUID> {
    Optional<Account> findByAccountNumber(String accountNumber);

    List<Account> findAllByCustomerId(UUID customerId);

    boolean existsByAccountNumber(String accountNumber);
}
