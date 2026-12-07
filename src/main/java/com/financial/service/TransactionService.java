
package com.financial.service;

import com.financial.dto.*;
import com.financial.entity.*;
import com.financial.exception.IdempotencyConflictException;
import com.financial.exception.ResourceNotFoundException;
import com.financial.repository.AccountRepository;
import com.financial.repository.LedgerEntryRepository;
import com.financial.repository.TransactionRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.data.jpa.domain.Specification;
import jakarta.persistence.criteria.Predicate;

import java.util.ArrayList;
import java.util.List;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;
import java.util.stream.Stream;

@Service
public class TransactionService {

    private final AccountRepository accountRepository;
    private final TransactionRepository transactionRepository;
    private final LedgerEntryRepository ledgerEntryRepository;
    private final IdempotencyService idempotencyService;

    public TransactionService(
            AccountRepository accountRepository,
            TransactionRepository transactionRepository,
            LedgerEntryRepository ledgerEntryRepository,
            IdempotencyService idempotencyService
    ) {
        this.accountRepository = accountRepository;
        this.transactionRepository = transactionRepository;
        this.ledgerEntryRepository = ledgerEntryRepository;
        this.idempotencyService = idempotencyService;
    }

    private List<Account> lockAccounts(UUID firstId, UUID secondId) {

        List<UUID> accountIds = Stream.of(firstId, secondId)
                .distinct()
                .sorted()
                .toList();

        List<Account> accounts = new ArrayList<>();

        for (UUID accountId : accountIds) {
            Account account = accountRepository
                    .findByIdForUpdate(accountId)
                    .orElseThrow(() ->
                            new ResourceNotFoundException("Account not found")
                    );

            accounts.add(account);
        }

        return accounts;
    }

    private Account findAccount(List<Account> accounts, UUID accountId) {
        return accounts.stream()
                .filter(account -> account.getId().equals(accountId))
                .findFirst()
                .orElseThrow(() ->
                        new ResourceNotFoundException("Account not found"));
    }

    private void validateAmount(BigDecimal amount) {
        if (amount == null || amount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException(
                    "Transaction amount must be greater than zero"
            );
        }
    }

    private void validateCurrency(Account first, Account second) {
        if (!first.getCurrency().getCode()
                .equals(second.getCurrency().getCode())) {
            throw new IllegalArgumentException(
                    "Account currencies do not match"
            );
        }
    }

    private void validateActive(Account account) {
        if (account.getStatus() != com.financial.entity.AccountStatus.ACTIVE) {
            throw new IllegalArgumentException(
                    "Account is not active"
            );
        }
    }

    private void validateBalance(Account account, BigDecimal amount) {
        if (account.getBalance().compareTo(amount) < 0) {
            throw new IllegalArgumentException(
                    "Insufficient account balance"
            );
        }
    }

    private void updateBalance(
            Account account,
            EntryType entryType,
            BigDecimal amount
    ) {
        boolean increase =
                (account.getAccountType() == AccountType.CUSTOMER
                        && entryType == EntryType.CREDIT)
                        || (account.getAccountType() == AccountType.SYSTEM
                        && entryType == EntryType.DEBIT);

        BigDecimal newBalance = increase
                ? account.getBalance().add(amount)
                : account.getBalance().subtract(amount);

        if (newBalance.compareTo(BigDecimal.ZERO) < 0) {
            throw new IllegalArgumentException(
                    "Insufficient account balance"
            );
        }

        account.setBalance(newBalance);
    }

    private TransactionResponse mapToResponse(
            FinancialTransaction transaction
    ) {
        return new TransactionResponse(
                transaction.getId(),
                transaction.getTransactionNo(),
                transaction.getTransactionType(),
                transaction.getStatus(),
                transaction.getSourceAccount().getId(),
                transaction.getDestinationAccount().getId(),
                transaction.getCurrency().getCode(),
                transaction.getAmount(),
                transaction.getDescription(),
                transaction.getCreatedAt(),
                transaction.getCompletedAt()
        );
    }

    private String generateTransactionNo() {
        return "TXN-" + UUID.randomUUID()
                .toString()
                .replace("-", "")
                .toUpperCase();
    }

    @Transactional
    public TransactionResponse deposit(DepositRequest request,String idempotencyKey) {

        validateAmount(request.amount());

        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            throw new IllegalArgumentException(
                    "Idempotency-Key header is required"
            );
        }

        // Müşteri hesabını bul
        Account customerAccount = accountRepository
                .findById(request.accountId())
                .orElseThrow(() ->
                        new ResourceNotFoundException("Account not found"));

        // Sistem hesabını henüz kilitlemeden bul
        Account systemAccount = accountRepository
                .findByCurrencyCodeAndAccountType(
                        customerAccount.getCurrency().getCode(),
                        AccountType.SYSTEM
                )
                .orElseThrow(() ->
                        new ResourceNotFoundException("System account not found"));

        // İki hesabı tek seferde ve sıralı şekilde kilitle
        List<Account> lockedAccounts = lockAccounts(
                customerAccount.getId(),
                systemAccount.getId()
        );

        customerAccount = findAccount(
                lockedAccounts, customerAccount.getId());

        systemAccount = findAccount(
                lockedAccounts, systemAccount.getId());

        validateActive(customerAccount);

        String requestHash = generateDepositHash(request);

        IdempotencyClaim claim = idempotencyService.claimKey(
                customerAccount.getCustomer().getId(),
                idempotencyKey,
                requestHash
        );

        IdempotencyKey savedKey = claim.key();

        if (!claim.newlyCreated()) {

            if (!savedKey.getRequestHash().equals(requestHash)) {
                throw new IdempotencyConflictException(
                        "Idempotency key was used with a different request"
                );
            }

            if (savedKey.getTransaction() == null) {
                throw new IllegalStateException(
                        "Previous request has no transaction result"
                );
            }

            return mapToResponse(savedKey.getTransaction());
        }

        validateCurrency(customerAccount, systemAccount);

        int decimalPlaces =
                customerAccount.getCurrency().getDecimalPlaces();

        if (request.amount().scale() > decimalPlaces) {
            throw new IllegalArgumentException(
                    "Invalid amount precision for currency"
            );
        }

        // İşlem kaydı
        FinancialTransaction transaction = new FinancialTransaction();

        transaction.setTransactionNo(generateTransactionNo());
        transaction.setTransactionType(TransactionType.DEPOSIT);
        transaction.setStatus(TransactionStatus.PENDING);
        transaction.setSourceAccount(systemAccount);
        transaction.setDestinationAccount(customerAccount);
        transaction.setCurrency(customerAccount.getCurrency());
        transaction.setAmount(request.amount());
        transaction.setDescription(request.description());

        transaction = transactionRepository.save(transaction);

        // Bakiyeleri güncelle
        updateBalance(systemAccount, EntryType.DEBIT, request.amount());
        updateBalance(customerAccount, EntryType.CREDIT, request.amount());

        // Çift taraflı muhasebe kayıtları
        LedgerEntry systemEntry = new LedgerEntry();
        systemEntry.setTransaction(transaction);
        systemEntry.setAccount(systemAccount);
        systemEntry.setEntryType(EntryType.DEBIT);
        systemEntry.setAmount(request.amount());

        LedgerEntry customerEntry = new LedgerEntry();
        customerEntry.setTransaction(transaction);
        customerEntry.setAccount(customerAccount);
        customerEntry.setEntryType(EntryType.CREDIT);
        customerEntry.setAmount(request.amount());

        ledgerEntryRepository.saveAll(
                List.of(systemEntry, customerEntry)
        );

        transaction.setStatus(TransactionStatus.SUCCESS);
        transaction.setCompletedAt(LocalDateTime.now());

        transaction = transactionRepository.save(transaction);

        idempotencyService.linkTransaction(savedKey, transaction);

        return mapToResponse(transaction);
    }

    @Transactional
    public TransactionResponse withdraw(WithdrawalRequest request,String idempotencyKey) {

        validateAmount(request.amount());

        // Müşteri hesabını bul
        Account customerAccount = accountRepository
                .findById(request.accountId())
                .orElseThrow(() ->
                        new ResourceNotFoundException("Account not found"));

        // Sistem hesabını bul
        Account systemAccount = accountRepository
                .findByCurrencyCodeAndAccountType(
                        customerAccount.getCurrency().getCode(),
                        AccountType.SYSTEM
                )
                .orElseThrow(() ->
                        new ResourceNotFoundException("System account not found"));

        // Hesapları sıralı şekilde kilitle
        List<Account> lockedAccounts = lockAccounts(
                customerAccount.getId(),
                systemAccount.getId()
        );

        customerAccount = findAccount(
                lockedAccounts, customerAccount.getId());

        systemAccount = findAccount(
                lockedAccounts, systemAccount.getId());

        // Hesap kontrolleri
        validateActive(customerAccount);
        validateActive(systemAccount);
        validateCurrency(customerAccount, systemAccount);
        validateBalance(customerAccount, request.amount());
        validateBalance(systemAccount, request.amount());


        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            throw new IllegalArgumentException(
                    "Idempotency-Key header is required"
            );
        }

        String requestHash = generateWithdrawalHash(request);

        IdempotencyClaim claim = idempotencyService.claimKey(
                customerAccount.getCustomer().getId(),
                idempotencyKey,
                requestHash
        );

        IdempotencyKey savedKey = claim.key();

        if (!claim.newlyCreated()) {

            if (!savedKey.getRequestHash().equals(requestHash)) {
                throw new IdempotencyConflictException(
                        "Idempotency key was used with a different request"
                );
            }

            if (savedKey.getTransaction() == null) {
                throw new IllegalStateException(
                        "Previous request has no transaction result"
                );
            }

            return mapToResponse(savedKey.getTransaction());
        }


        // Para birimi hassasiyet kontrolü
        int decimalPlaces =
                customerAccount.getCurrency().getDecimalPlaces();

        if (request.amount().scale() > decimalPlaces) {
            throw new IllegalArgumentException(
                    "Invalid amount precision for currency"
            );
        }

        // İşlem kaydı
        FinancialTransaction transaction = new FinancialTransaction();

        transaction.setTransactionNo(generateTransactionNo());
        transaction.setTransactionType(TransactionType.WITHDRAWAL);
        transaction.setStatus(TransactionStatus.PENDING);
        transaction.setSourceAccount(customerAccount);
        transaction.setDestinationAccount(systemAccount);
        transaction.setCurrency(customerAccount.getCurrency());
        transaction.setAmount(request.amount());
        transaction.setDescription(request.description());

        transaction = transactionRepository.save(transaction);

        // Müşteri hesabı DEBIT: bakiye azalır
        updateBalance(customerAccount, EntryType.DEBIT, request.amount());

        // Sistem hesabı CREDIT: bakiye azalır
        updateBalance(systemAccount, EntryType.CREDIT, request.amount());

        // Müşteri ledger kaydı
        LedgerEntry customerEntry = new LedgerEntry();
        customerEntry.setTransaction(transaction);
        customerEntry.setAccount(customerAccount);
        customerEntry.setEntryType(EntryType.DEBIT);
        customerEntry.setAmount(request.amount());

        // Sistem ledger kaydı
        LedgerEntry systemEntry = new LedgerEntry();
        systemEntry.setTransaction(transaction);
        systemEntry.setAccount(systemAccount);
        systemEntry.setEntryType(EntryType.CREDIT);
        systemEntry.setAmount(request.amount());

        ledgerEntryRepository.saveAll(
                List.of(customerEntry, systemEntry)
        );

        // İşlemi tamamla
        transaction.setStatus(TransactionStatus.SUCCESS);
        transaction.setCompletedAt(LocalDateTime.now());

        transaction = transactionRepository.save(transaction);
        idempotencyService.linkTransaction(savedKey, transaction);

        return mapToResponse(transaction);
    }

    @Transactional
    public TransactionResponse transfer(TransferRequest request,String idempotencyKey) {

        validateAmount(request.amount());

        // Aynı hesaba transfer yapılamaz
        if (request.sourceAccountId()
                .equals(request.destinationAccountId())) {
            throw new IllegalArgumentException(
                    "Source and destination accounts cannot be the same"
            );
        }

        // Lock both accounts before loading their balances into the transaction.
        List<Account> lockedAccounts = lockAccounts(
                request.sourceAccountId(),
                request.destinationAccountId()
        );

        Account sourceAccount = findAccount(
                lockedAccounts, request.sourceAccountId());

        Account destinationAccount = findAccount(
                lockedAccounts, request.destinationAccountId());

        // Hesap kontrolleri
        validateActive(sourceAccount);
        validateActive(destinationAccount);

        if (sourceAccount.getAccountType() != AccountType.CUSTOMER
                || destinationAccount.getAccountType() != AccountType.CUSTOMER) {
            throw new IllegalArgumentException(
                    "Transfers are only allowed between customer accounts"
            );
        }

        validateCurrency(sourceAccount, destinationAccount);
        validateBalance(sourceAccount, request.amount());

        // Para birimi hassasiyet kontrolü
        int decimalPlaces =
                sourceAccount.getCurrency().getDecimalPlaces();

        if (request.amount().scale() > decimalPlaces) {
            throw new IllegalArgumentException(
                    "Invalid amount precision for currency"
            );
        }


        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            throw new IllegalArgumentException(
                    "Idempotency-Key header is required"
            );
        }

        String requestHash = generateTransferHash(request);

        IdempotencyClaim claim = idempotencyService.claimKey(
                sourceAccount.getCustomer().getId(),
                idempotencyKey,
                requestHash
        );

        IdempotencyKey savedKey = claim.key();

        if (!claim.newlyCreated()) {

            if (!savedKey.getRequestHash().equals(requestHash)) {
                throw new IdempotencyConflictException(
                        "Idempotency key was used with a different request"
                );
            }

            if (savedKey.getTransaction() == null) {
                throw new IllegalStateException(
                        "Previous request has no transaction result"
                );
            }

            return mapToResponse(savedKey.getTransaction());
        }

        // İşlem kaydı oluştur
        FinancialTransaction transaction = new FinancialTransaction();

        transaction.setTransactionNo(generateTransactionNo());
        transaction.setTransactionType(TransactionType.TRANSFER);
        transaction.setStatus(TransactionStatus.PENDING);
        transaction.setSourceAccount(sourceAccount);
        transaction.setDestinationAccount(destinationAccount);
        transaction.setCurrency(sourceAccount.getCurrency());
        transaction.setAmount(request.amount());
        transaction.setDescription(request.description());

        transaction = transactionRepository.save(transaction);

        // Kaynak hesaptan para düş
        updateBalance(
                sourceAccount,
                EntryType.DEBIT,
                request.amount()
        );

        // Hedef hesaba para ekle
        updateBalance(
                destinationAccount,
                EntryType.CREDIT,
                request.amount()
        );

        // Kaynak hesap ledger kaydı
        LedgerEntry debitEntry = new LedgerEntry();
        debitEntry.setTransaction(transaction);
        debitEntry.setAccount(sourceAccount);
        debitEntry.setEntryType(EntryType.DEBIT);
        debitEntry.setAmount(request.amount());

        // Hedef hesap ledger kaydı
        LedgerEntry creditEntry = new LedgerEntry();
        creditEntry.setTransaction(transaction);
        creditEntry.setAccount(destinationAccount);
        creditEntry.setEntryType(EntryType.CREDIT);
        creditEntry.setAmount(request.amount());

        ledgerEntryRepository.saveAll(
                List.of(debitEntry, creditEntry)
        );

        // İşlemi tamamla
        transaction.setStatus(TransactionStatus.SUCCESS);
        transaction.setCompletedAt(LocalDateTime.now());

        transaction = transactionRepository.save(transaction);
        idempotencyService.linkTransaction(savedKey, transaction);

        return mapToResponse(transaction);
    }

    @Transactional(readOnly = true)
    public Page<TransactionResponse> getAccountTransactions(
            UUID accountId,
            TransactionType type,
            TransactionStatus status,
            LocalDateTime startDate,
            LocalDateTime endDate,
            Pageable pageable
    ) {
        if (!accountRepository.existsById(accountId)) {
            throw new ResourceNotFoundException("Account not found");
        }

        if (startDate != null && endDate != null
                && startDate.isAfter(endDate)) {
            throw new IllegalArgumentException(
                    "Start date cannot be after end date"
            );
        }

        Specification<FinancialTransaction> specification =
                (root, query, cb) -> {

                    List<Predicate> predicates = new ArrayList<>();

                    predicates.add(
                            cb.or(
                                    cb.equal(
                                            root.get("sourceAccount").get("id"),
                                            accountId
                                    ),
                                    cb.equal(
                                            root.get("destinationAccount").get("id"),
                                            accountId
                                    )
                            )
                    );

                    if (type != null) {
                        predicates.add(
                                cb.equal(root.get("transactionType"), type)
                        );
                    }

                    if (status != null) {
                        predicates.add(
                                cb.equal(root.get("status"), status)
                        );
                    }

                    if (startDate != null) {
                        predicates.add(
                                cb.greaterThanOrEqualTo(
                                        root.get("createdAt"),
                                        startDate
                                )
                        );
                    }

                    if (endDate != null) {
                        predicates.add(
                                cb.lessThanOrEqualTo(
                                        root.get("createdAt"),
                                        endDate
                                )
                        );
                    }

                    return cb.and(predicates.toArray(new Predicate[0]));
                };

        return transactionRepository.findAll(specification, pageable)
                .map(this::mapToResponse);
    }

    private String generateDepositHash(DepositRequest request) {
        String requestData = String.join("|",
                "DEPOSIT",
                request.accountId().toString(),
                request.amount().stripTrailingZeros().toPlainString(),
                request.description() == null ? "" : request.description()
        );

        return idempotencyService.generateHash(requestData);
    }

    private String generateWithdrawalHash(WithdrawalRequest request) {
        String requestData = String.join("|",
                "WITHDRAWAL",
                request.accountId().toString(),
                request.amount().stripTrailingZeros().toPlainString(),
                request.description() == null ? "" : request.description()
        );

        return idempotencyService.generateHash(requestData);
    }

    private String generateTransferHash(TransferRequest request) {
        String requestData = String.join("|",
                "TRANSFER",
                request.sourceAccountId().toString(),
                request.destinationAccountId().toString(),
                request.amount().stripTrailingZeros().toPlainString(),
                request.description() == null ? "" : request.description()
        );

        return idempotencyService.generateHash(requestData);
    }

}
