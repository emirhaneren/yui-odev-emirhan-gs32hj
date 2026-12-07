package com.financial.service;

import com.financial.dto.DepositRequest;
import com.financial.dto.IdempotencyClaim;
import com.financial.dto.TransferRequest;
import com.financial.dto.WithdrawalRequest;
import com.financial.entity.Account;
import com.financial.entity.AccountStatus;
import com.financial.entity.AccountType;
import com.financial.entity.Currency;
import com.financial.entity.Customer;
import com.financial.entity.EntryType;
import com.financial.entity.FinancialTransaction;
import com.financial.entity.IdempotencyKey;
import com.financial.entity.LedgerEntry;
import com.financial.entity.TransactionStatus;
import com.financial.entity.TransactionType;
import com.financial.exception.IdempotencyConflictException;
import com.financial.repository.AccountRepository;
import com.financial.repository.LedgerEntryRepository;
import com.financial.repository.TransactionRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TransactionServiceTest {

    @Mock
    private AccountRepository accountRepository;
    @Mock
    private TransactionRepository transactionRepository;
    @Mock
    private LedgerEntryRepository ledgerEntryRepository;
    @Mock
    private IdempotencyService idempotencyService;

    @InjectMocks
    private TransactionService transactionService;

    private Currency currency;
    private Customer customer;
    private Account source;
    private Account destination;
    private Account system;

    @BeforeEach
    void setUp() {
        currency = new Currency();
        currency.setCode("USD");
        currency.setDecimalPlaces((short) 2);

        customer = new Customer();
        customer.setId(UUID.randomUUID());

        source = account(AccountType.CUSTOMER, "100.00", customer);
        destination = account(AccountType.CUSTOMER, "10.00", new Customer());
        system = account(AccountType.SYSTEM, "1000.00", null);

        lenient().when(transactionRepository.save(any(FinancialTransaction.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        lenient().when(idempotencyService.generateHash(anyString())).thenReturn("request-hash");
    }

    @Test
    void transferMovesMoneyAndCreatesBalancedLedgerEntries() {
        prepareTransfer();
        IdempotencyKey key = keyWithHash("request-hash");
        when(idempotencyService.claimKey(
                customer.getId(), "transfer-1", "request-hash"
        )).thenReturn(new IdempotencyClaim(key, true));

        var response = transactionService.transfer(
                new TransferRequest(source.getId(), destination.getId(),
                        new BigDecimal("25.00"), "payment"),
                "transfer-1"
        );

        assertEquals(new BigDecimal("75.00"), source.getBalance());
        assertEquals(new BigDecimal("35.00"), destination.getBalance());
        assertEquals(TransactionType.TRANSFER, response.transactionType());
        assertEquals(TransactionStatus.SUCCESS, response.status());
        assertEquals(source.getId(), response.sourceAccountId());
        assertEquals(destination.getId(), response.destinationAccountId());

        ArgumentCaptor<List<LedgerEntry>> entriesCaptor = ArgumentCaptor.captor();
        verify(ledgerEntryRepository).saveAll(entriesCaptor.capture());
        List<LedgerEntry> entries = entriesCaptor.getValue();
        assertEquals(2, entries.size());
        assertEquals(EntryType.DEBIT, entries.get(0).getEntryType());
        assertEquals(EntryType.CREDIT, entries.get(1).getEntryType());
        assertEquals(source, entries.get(0).getAccount());
        assertEquals(destination, entries.get(1).getAccount());
        verify(idempotencyService).linkTransaction(eq(key), any(FinancialTransaction.class));
    }

    @Test
    void transferRejectsSameSourceAndDestinationWithoutRepositoryCalls() {
        UUID accountId = UUID.randomUUID();

        assertThrows(IllegalArgumentException.class, () ->
                transactionService.transfer(
                        new TransferRequest(accountId, accountId,
                                new BigDecimal("1.00"), null),
                        "transfer-1"
                )
        );

        verify(accountRepository, never()).findById(any(UUID.class));
    }

    @Test
    void transferRejectsInsufficientBalance() {
        source.setBalance(new BigDecimal("10.00"));
        prepareTransfer();

        assertThrows(IllegalArgumentException.class, () ->
                transactionService.transfer(
                        new TransferRequest(source.getId(), destination.getId(),
                                new BigDecimal("11.00"), null),
                        "transfer-1"
                )
        );

        verify(idempotencyService, never()).claimKey(
                any(UUID.class), anyString(), anyString()
        );
        verify(transactionRepository, never()).save(any(FinancialTransaction.class));
    }

    @Test
    void transferReturnsPreviousResultForMatchingIdempotencyKey() {
        prepareTransfer();
        FinancialTransaction previous = transaction(source, destination, "25.00");
        previous.setStatus(TransactionStatus.SUCCESS);
        IdempotencyKey key = keyWithHash("request-hash");
        key.setTransaction(previous);
        when(idempotencyService.claimKey(
                customer.getId(), "transfer-1", "request-hash"
        )).thenReturn(new IdempotencyClaim(key, false));

        var response = transactionService.transfer(
                new TransferRequest(source.getId(), destination.getId(),
                        new BigDecimal("25.00"), "payment"),
                "transfer-1"
        );

        assertEquals(TransactionStatus.SUCCESS, response.status());
        assertEquals(new BigDecimal("100.00"), source.getBalance());
        assertEquals(new BigDecimal("10.00"), destination.getBalance());
        verify(transactionRepository, never()).save(any(FinancialTransaction.class));
        verify(ledgerEntryRepository, never()).saveAll(anyCollection());
    }

    @Test
    void transferRejectsReusedIdempotencyKeyWithDifferentRequest() {
        prepareTransfer();
        IdempotencyKey key = keyWithHash("different-hash");
        when(idempotencyService.claimKey(
                customer.getId(), "transfer-1", "request-hash"
        )).thenReturn(new IdempotencyClaim(key, false));

        assertThrows(IdempotencyConflictException.class, () ->
                transactionService.transfer(
                        new TransferRequest(source.getId(), destination.getId(),
                                new BigDecimal("25.00"), "payment"),
                        "transfer-1"
                )
        );
    }

    @Test
    void depositCreditsCustomerAccountAndPersistsLedgerEntries() {
        when(accountRepository.findById(source.getId()))
                .thenReturn(Optional.of(source));
        when(accountRepository.findByCurrencyCodeAndAccountType("USD", AccountType.SYSTEM))
                .thenReturn(Optional.of(system));
        when(accountRepository.findByIdForUpdate(source.getId()))
                .thenReturn(Optional.of(source));
        when(accountRepository.findByIdForUpdate(system.getId()))
                .thenReturn(Optional.of(system));
        IdempotencyKey key = keyWithHash("request-hash");
        when(idempotencyService.claimKey(
                customer.getId(), "deposit-1", "request-hash"
        )).thenReturn(new IdempotencyClaim(key, true));

        var response = transactionService.deposit(
                new DepositRequest(source.getId(), new BigDecimal("20.00"), "cash"),
                "deposit-1"
        );

        assertEquals(new BigDecimal("120.00"), source.getBalance());
        assertEquals(new BigDecimal("1020.00"), system.getBalance());
        assertEquals(TransactionType.DEPOSIT, response.transactionType());
        assertEquals(TransactionStatus.SUCCESS, response.status());
        verify(ledgerEntryRepository).saveAll(anyCollection());
        verify(idempotencyService).linkTransaction(eq(key), any(FinancialTransaction.class));
    }

    @Test
    void withdrawalDebitsCustomerAccountAndSystemAccount() {
        source.setBalance(new BigDecimal("100.00"));
        when(accountRepository.findById(source.getId())).thenReturn(Optional.of(source));
        when(accountRepository.findByCurrencyCodeAndAccountType("USD", AccountType.SYSTEM))
                .thenReturn(Optional.of(system));
        when(accountRepository.findByIdForUpdate(source.getId()))
                .thenReturn(Optional.of(source));
        when(accountRepository.findByIdForUpdate(system.getId()))
                .thenReturn(Optional.of(system));
        IdempotencyKey key = keyWithHash("request-hash");
        when(idempotencyService.claimKey(
                customer.getId(), "withdrawal-1", "request-hash"
        )).thenReturn(new IdempotencyClaim(key, true));

        var response = transactionService.withdraw(
                new WithdrawalRequest(source.getId(), new BigDecimal("15.00"), "cash"),
                "withdrawal-1"
        );

        assertEquals(new BigDecimal("85.00"), source.getBalance());
        assertEquals(new BigDecimal("985.00"), system.getBalance());
        assertEquals(TransactionType.WITHDRAWAL, response.transactionType());
        assertEquals(TransactionStatus.SUCCESS, response.status());
        verify(ledgerEntryRepository).saveAll(anyCollection());
    }

    @Test
    void depositRequiresIdempotencyKey() {
        assertThrows(IllegalArgumentException.class, () ->
                transactionService.deposit(
                        new DepositRequest(source.getId(), new BigDecimal("1.00"), null),
                        " "
                )
        );

        verify(accountRepository, never()).findById(any(UUID.class));
    }

    private void prepareTransfer() {
        when(accountRepository.findByIdForUpdate(source.getId()))
                .thenReturn(Optional.of(source));
        when(accountRepository.findByIdForUpdate(destination.getId()))
                .thenReturn(Optional.of(destination));
    }

    private Account account(AccountType type, String balance, Customer accountCustomer) {
        Account account = new Account();
        account.setId(UUID.randomUUID());
        account.setCustomer(accountCustomer);
        account.setCurrency(currency);
        account.setBalance(new BigDecimal(balance));
        account.setAccountType(type);
        account.setStatus(AccountStatus.ACTIVE);
        return account;
    }

    private IdempotencyKey keyWithHash(String hash) {
        IdempotencyKey key = new IdempotencyKey();
        key.setRequestHash(hash);
        return key;
    }

    private FinancialTransaction transaction(
            Account transactionSource,
            Account transactionDestination,
            String amount
    ) {
        FinancialTransaction transaction = new FinancialTransaction();
        transaction.setTransactionNo("TXN-previous");
        transaction.setTransactionType(TransactionType.TRANSFER);
        transaction.setStatus(TransactionStatus.SUCCESS);
        transaction.setSourceAccount(transactionSource);
        transaction.setDestinationAccount(transactionDestination);
        transaction.setCurrency(currency);
        transaction.setAmount(new BigDecimal(amount));
        return transaction;
    }
}
