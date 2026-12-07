package com.financial.service;

import com.financial.dto.CreateCustomerRequest;
import com.financial.entity.Customer;
import com.financial.exception.ResourceAlreadyExistsException;
import com.financial.exception.ResourceNotFoundException;
import com.financial.repository.CustomerRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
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
class CustomerServiceTest {

    @Mock
    private CustomerRepository customerRepository;

    @InjectMocks
    private CustomerService customerService;

    @Test
    void createCustomerTrimsNamesAndNormalizesEmail() {
        when(customerRepository.existsByEmail("person@example.com"))
                .thenReturn(false);
        when(customerRepository.save(any(Customer.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        var response = customerService.createCustomer(
                new CreateCustomerRequest("  Ada ", " Lovelace  ", " PERSON@Example.com ")
        );

        assertEquals("Ada", response.firstName());
        assertEquals("Lovelace", response.lastName());
        assertEquals("person@example.com", response.email());
        verify(customerRepository).existsByEmail("person@example.com");
        verify(customerRepository).save(any(Customer.class));
    }

    @Test
    void createCustomerRejectsDuplicateEmail() {
        when(customerRepository.existsByEmail("person@example.com"))
                .thenReturn(true);

        assertThrows(ResourceAlreadyExistsException.class, () ->
                customerService.createCustomer(
                        new CreateCustomerRequest("Ada", "Lovelace", " PERSON@example.com ")
                )
        );
    }

    @Test
    void getCustomerReturnsCustomerWhenFound() {
        UUID customerId = UUID.randomUUID();
        Customer customer = new Customer();
        customer.setId(customerId);
        customer.setFirstName("Ada");
        customer.setLastName("Lovelace");
        customer.setEmail("ada@example.com");
        when(customerRepository.findById(customerId))
                .thenReturn(Optional.of(customer));

        var response = customerService.getCustomer(customerId);

        assertEquals(customerId, response.id());
        assertEquals("ada@example.com", response.email());
    }

    @Test
    void getCustomerThrowsWhenMissing() {
        UUID customerId = UUID.randomUUID();
        when(customerRepository.findById(customerId)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class, () ->
                customerService.getCustomer(customerId)
        );
    }
}
