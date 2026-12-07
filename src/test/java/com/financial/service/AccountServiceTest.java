package com.financial.service;

import com.financial.dto.CreateAccountRequest;
import com.financial.entity.Account;
import com.financial.entity.AccountStatus;
import com.financial.entity.AccountType;
import com.financial.entity.Currency;
import com.financial.entity.Customer;
import com.financial.exception.ResourceNotFoundException;
import com.financial.repository.AccountRepository;
import com.financial.repository.CurrencyRepository;
import com.financial.repository.CustomerRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AccountServiceTest {

    @Mock
    private AccountRepository accountRepository;
    @Mock
    private CustomerRepository customerRepository;
    @Mock
    private CurrencyRepository currencyRepository;

    @InjectMocks
    private AccountService accountService;

    @Test
    void createAccountUsesUppercaseCurrencyAndActiveCustomerAccount() {
        UUID customerId = UUID.randomUUID();
        Customer customer = new Customer();
        customer.setId(customerId);
        Currency currency = new Currency();
        currency.setCode("USD");
        when(customerRepository.findById(customerId)).thenReturn(Optional.of(customer));
        when(currencyRepository.findById("USD")).thenReturn(Optional.of(currency));
        when(accountRepository.save(any(Account.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        var response = accountService.createAccount(
                new CreateAccountRequest(customerId, "usd")
        );

        ArgumentCaptor<Account> accountCaptor = ArgumentCaptor.forClass(Account.class);
        verify(accountRepository).save(accountCaptor.capture());
        Account saved = accountCaptor.getValue();
        assertEquals(customer, saved.getCustomer());
        assertEquals(currency, saved.getCurrency());
        assertEquals(AccountType.CUSTOMER, saved.getAccountType());
        assertEquals(AccountStatus.ACTIVE, saved.getStatus());
        assertEquals(customerId, response.customerId());
        assertEquals("USD", response.currencyCode());
        assertEquals(16, response.accountNumber().length());
    }

    @Test
    void createAccountThrowsWhenCustomerIsMissing() {
        UUID customerId = UUID.randomUUID();
        when(customerRepository.findById(customerId)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class, () ->
                accountService.createAccount(new CreateAccountRequest(customerId, "USD"))
        );
    }

    @Test
    void getCustomerAccountsThrowsWhenCustomerIsMissing() {
        UUID customerId = UUID.randomUUID();
        when(customerRepository.existsById(customerId)).thenReturn(false);

        assertThrows(ResourceNotFoundException.class, () ->
                accountService.getCustomerAccounts(customerId)
        );
    }
}
