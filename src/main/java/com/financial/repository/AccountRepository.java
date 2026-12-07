package com.financial.repository;

import com.financial.entity.Account;
import com.financial.entity.AccountType;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface AccountRepository extends JpaRepository<Account, UUID> {

    Optional<Account> findByAccountNumber(String accountNumber);

    List<Account> findAllByCustomerId(UUID customerId);

    boolean existsByAccountNumber(String accountNumber);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT a FROM Account a WHERE a.id = :accountId")
    Optional<Account> findByIdForUpdate(
            @Param("accountId") UUID accountId
    );

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT a FROM Account a
            WHERE a.currency.code = :currencyCode
            AND a.accountType = :accountType
            """)
    Optional<Account> findByCurrencyAndAccountTypeForUpdate(
            @Param("currencyCode") String currencyCode,
            @Param("accountType") AccountType accountType
    );

    Optional<Account> findByCurrencyCodeAndAccountType(
            String currencyCode,
            AccountType accountType
    );

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
        SELECT a FROM Account a
        WHERE a.id IN :accountIds
        ORDER BY a.id
        """)
    List<Account> findAllByIdInForUpdate(
            @Param("accountIds") Collection<UUID> accountIds
    );

}