package com.financial;

import com.financial.dto.TransactionResponse;
import com.financial.dto.TransferRequest;
import com.financial.entity.Account;
import com.financial.entity.AccountStatus;
import com.financial.entity.AccountType;
import com.financial.entity.Currency;
import com.financial.entity.Customer;
import com.financial.entity.EntryType;
import com.financial.entity.LedgerEntry;
import com.financial.entity.TransactionStatus;
import com.financial.repository.AccountRepository;
import com.financial.repository.CustomerRepository;
import com.financial.repository.CurrencyRepository;
import com.financial.repository.LedgerEntryRepository;
import com.financial.repository.TransactionRepository;
import com.financial.service.TransactionService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest
class ConcurrentTransferIntegrationTest {

    private static final BigDecimal INITIAL_BALANCE = new BigDecimal("1000.00");
    private static final BigDecimal TRANSFER_AMOUNT = new BigDecimal("100.00");
    private static final long REQUEST_TIMEOUT_SECONDS = 30;

    @Autowired
    private TransactionService transactionService;

    @Autowired
    private AccountRepository accountRepository;

    @Autowired
    private CustomerRepository customerRepository;

    @Autowired
    private CurrencyRepository currencyRepository;

    @Autowired
    private LedgerEntryRepository ledgerEntryRepository;

    @Autowired
    private TransactionRepository transactionRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void simultaneousOppositeTransfersCompleteWithoutDeadlockOrBalanceDrift()
            throws Exception {
        UUID customerAId = null;
        UUID customerBId = null;
        UUID accountAId = null;
        UUID accountBId = null;
        UUID runId = UUID.randomUUID();
        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);

        try {
            Currency tryCurrency = currencyRepository.findById("TRY")
                    .orElseThrow(() -> new AssertionError("TRY currency is missing"));
            Customer customerA = saveCustomer("A", runId);
            customerAId = customerA.getId();
            Customer customerB = saveCustomer("B", runId);
            customerBId = customerB.getId();
            Account accountA = saveAccount(
                    customerA, tryCurrency, runId, "A"
            );
            accountAId = accountA.getId();
            Account accountB = saveAccount(
                    customerB, tryCurrency, runId, "B"
            );
            accountBId = accountB.getId();

            Future<TransactionResponse> transferAToB = executor.submit(() -> {
                ready.countDown();
                awaitStart(start);
                return transactionService.transfer(
                        new TransferRequest(
                                accountA.getId(),
                                accountB.getId(),
                                TRANSFER_AMOUNT,
                                "Concurrent integration test"
                        ),
                        "it-" + runId + "-a-to-b"
                );
            });
            Future<TransactionResponse> transferBToA = executor.submit(() -> {
                ready.countDown();
                awaitStart(start);
                return transactionService.transfer(
                        new TransferRequest(
                                accountB.getId(),
                                accountA.getId(),
                                TRANSFER_AMOUNT,
                                "Concurrent integration test"
                        ),
                        "it-" + runId + "-b-to-a"
                );
            });

            assertTrue(ready.await(10, TimeUnit.SECONDS),
                    "Both transfer workers should be ready before starting");
            start.countDown();

            TransactionResponse responseAToB = transferAToB.get(
                    REQUEST_TIMEOUT_SECONDS, TimeUnit.SECONDS
            );
            TransactionResponse responseBToA = transferBToA.get(
                    REQUEST_TIMEOUT_SECONDS, TimeUnit.SECONDS
            );

            assertEquals(TransactionStatus.SUCCESS, responseAToB.status());
            assertEquals(TransactionStatus.SUCCESS, responseBToA.status());
            assertEquals(TransactionStatus.SUCCESS,
                    transactionRepository.findById(responseAToB.id())
                            .orElseThrow().getStatus());
            assertEquals(TransactionStatus.SUCCESS,
                    transactionRepository.findById(responseBToA.id())
                            .orElseThrow().getStatus());
            assertEquals(0, accountRepository.findById(accountAId).orElseThrow()
                    .getBalance().compareTo(INITIAL_BALANCE));
            assertEquals(0, accountRepository.findById(accountBId).orElseThrow()
                    .getBalance().compareTo(INITIAL_BALANCE));

            List<LedgerEntry> entries = new ArrayList<>();
            entries.addAll(ledgerEntryRepository.findAllByTransactionId(responseAToB.id()));
            entries.addAll(ledgerEntryRepository.findAllByTransactionId(responseBToA.id()));
            assertEquals(4, entries.size(), "Each transfer should create two ledger entries");

            BigDecimal debitTotal = totalFor(entries, EntryType.DEBIT);
            BigDecimal creditTotal = totalFor(entries, EntryType.CREDIT);
            assertEquals(0, debitTotal.compareTo(creditTotal),
                    "Total ledger debits must equal total ledger credits");
            assertEquals(0, new BigDecimal("200.00").compareTo(debitTotal));
            assertEquals(0, new BigDecimal("200.00").compareTo(creditTotal));
        } finally {
            start.countDown();
            executor.shutdownNow();
            boolean workersTerminated = false;
            try {
                workersTerminated = executor.awaitTermination(
                        REQUEST_TIMEOUT_SECONDS, TimeUnit.SECONDS
                );
            } finally {
                cleanTestData(customerAId, customerBId, accountAId, accountBId);
            }
            assertTrue(workersTerminated,
                    "Transfer workers should terminate without hanging");
        }
    }

    private Customer saveCustomer(String label, UUID runId) {
        Customer customer = new Customer();
        customer.setFirstName("Concurrent");
        customer.setLastName(label);
        customer.setEmail("concurrent-" + runId + "-" + label + "@example.test");
        return customerRepository.saveAndFlush(customer);
    }

    private Account saveAccount(
            Customer customer,
            Currency currency,
            UUID runId,
            String label
    ) {
        Account account = new Account();
        account.setCustomer(customer);
        account.setAccountNumber(
                "IT-" + runId.toString().replace("-", "").substring(0, 20) + "-" + label
        );
        account.setCurrency(currency);
        account.setBalance(INITIAL_BALANCE);
        account.setAccountType(AccountType.CUSTOMER);
        account.setStatus(AccountStatus.ACTIVE);
        return accountRepository.saveAndFlush(account);
    }

    private static void awaitStart(CountDownLatch start) throws InterruptedException {
        if (!start.await(10, TimeUnit.SECONDS)) {
            throw new IllegalStateException("Timed out waiting for concurrent start");
        }
    }

    private static BigDecimal totalFor(List<LedgerEntry> entries, EntryType type) {
        return entries.stream()
                .filter(entry -> entry.getEntryType() == type)
                .map(LedgerEntry::getAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private void cleanTestData(
            UUID customerAId,
            UUID customerBId,
            UUID accountAId,
            UUID accountBId
    ) {
        jdbcTemplate.update("""
                DELETE FROM idempotency_keys
                WHERE customer_id IN (?, ?)
                """, customerAId, customerBId);
        jdbcTemplate.update("""
                DELETE FROM ledger_entries
                WHERE transaction_id IN (
                    SELECT id FROM transactions
                    WHERE source_account_id IN (?, ?)
                       OR destination_account_id IN (?, ?)
                )
                """, accountAId, accountBId, accountAId, accountBId);
        jdbcTemplate.update("""
                DELETE FROM transactions
                WHERE source_account_id IN (?, ?)
                   OR destination_account_id IN (?, ?)
                """, accountAId, accountBId, accountAId, accountBId);
        jdbcTemplate.update(
                "DELETE FROM accounts WHERE id IN (?, ?)",
                accountAId, accountBId
        );
        jdbcTemplate.update(
                "DELETE FROM customers WHERE id IN (?, ?)",
                customerAId, customerBId
        );
    }
}
