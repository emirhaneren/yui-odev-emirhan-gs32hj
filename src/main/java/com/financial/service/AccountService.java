package com.financial.service;

import com.financial.dto.AccountResponse;
import com.financial.dto.CreateAccountRequest;
import com.financial.entity.Account;
import com.financial.entity.AccountStatus;
import com.financial.entity.AccountType;
import com.financial.entity.Currency;
import com.financial.exception.ResourceNotFoundException;
import com.financial.repository.AccountRepository;
import com.financial.repository.CurrencyRepository;
import com.financial.repository.CustomerRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class AccountService {

    private final AccountRepository accountRepository;
    private final CustomerRepository customerRepository;
    private final CurrencyRepository currencyRepository;

    @Transactional
    public AccountResponse createAccount(CreateAccountRequest request) {

        var customer = customerRepository.findById(request.customerId())
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Müşteri bulunamadı: " + request.customerId()
                ));

        Currency currency = currencyRepository.findById(
                        request.currencyCode().toUpperCase()
                )
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Para birimi bulunamadı: " + request.currencyCode()
                ));

        Account account = new Account();
        account.setCustomer(customer);
        account.setCurrency(currency);
        account.setAccountNumber(generateAccountNumber());
        account.setAccountType(AccountType.CUSTOMER);
        account.setStatus(AccountStatus.ACTIVE);

        Account savedAccount = accountRepository.save(account);

        return mapToResponse(savedAccount);
    }

    private String generateAccountNumber() {
        return UUID.randomUUID()
                .toString()
                .replace("-", "")
                .substring(0, 16)
                .toUpperCase();
    }

    private AccountResponse mapToResponse(Account account) {
        return new AccountResponse(
                account.getId(),
                account.getAccountNumber(),
                account.getCustomer().getId(),
                account.getCurrency().getCode(),
                account.getBalance(),
                account.getAccountType().name(),
                account.getStatus().name(),
                account.getCreatedAt()
        );
    }

    @Transactional(readOnly = true)
    public AccountResponse getAccount(UUID accountId) {

        Account account = accountRepository.findById(accountId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Hesap bulunamadı: " + accountId
                ));

        return mapToResponse(account);
    }

    @Transactional(readOnly = true)
    public List<AccountResponse> getCustomerAccounts(UUID customerId) {

        if (!customerRepository.existsById(customerId)) {
            throw new ResourceNotFoundException(
                    "Müşteri bulunamadı: " + customerId
            );
        }

        return accountRepository.findAllByCustomerId(customerId)
                .stream()
                .map(this::mapToResponse)
                .toList();
    }
}