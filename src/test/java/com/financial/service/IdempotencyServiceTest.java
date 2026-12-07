package com.financial.service;

import com.financial.entity.Customer;
import com.financial.entity.IdempotencyKey;
import com.financial.repository.IdempotencyKeyRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class IdempotencyServiceTest {

    @Mock
    private IdempotencyKeyRepository idempotencyKeyRepository;

    @InjectMocks
    private IdempotencyService idempotencyService;

    @Test
    void generateHashReturnsStableSha256Hash() {
        assertEquals(
                "2cf24dba5fb0a30e26e83b2ac5b9e29e1b161e5c1fa7425e73043362938b9824",
                idempotencyService.generateHash("hello")
        );
    }

    @Test
    void claimKeyReportsNewlyInsertedKey() {
        UUID customerId = UUID.randomUUID();
        IdempotencyKey key = new IdempotencyKey();
        key.setIdempotencyKey("request-1");
        key.setRequestHash("hash");
        when(idempotencyKeyRepository.insertIfAbsent(
                any(UUID.class), eq(customerId), eq("request-1"), eq("hash")
        )).thenReturn(1);
        when(idempotencyKeyRepository.findByCustomerIdAndIdempotencyKey(
                customerId, "request-1"
        )).thenReturn(Optional.of(key));

        var claim = idempotencyService.claimKey(customerId, "request-1", "hash");

        assertTrue(claim.newlyCreated());
        assertEquals(key, claim.key());
    }

    @Test
    void claimKeyReportsExistingKey() {
        UUID customerId = UUID.randomUUID();
        IdempotencyKey key = new IdempotencyKey();
        when(idempotencyKeyRepository.insertIfAbsent(
                any(UUID.class), eq(customerId), eq("request-1"), eq("hash")
        )).thenReturn(0);
        when(idempotencyKeyRepository.findByCustomerIdAndIdempotencyKey(
                customerId, "request-1"
        )).thenReturn(Optional.of(key));

        var claim = idempotencyService.claimKey(customerId, "request-1", "hash");

        assertFalse(claim.newlyCreated());
        assertEquals(key, claim.key());
    }

    @Test
    void claimKeyThrowsIfInsertedKeyCannotBeRetrieved() {
        UUID customerId = UUID.randomUUID();
        when(idempotencyKeyRepository.insertIfAbsent(
                any(UUID.class), eq(customerId), eq("request-1"), eq("hash")
        )).thenReturn(1);
        when(idempotencyKeyRepository.findByCustomerIdAndIdempotencyKey(
                customerId, "request-1"
        )).thenReturn(Optional.empty());

        assertThrows(IllegalStateException.class, () ->
                idempotencyService.claimKey(customerId, "request-1", "hash")
        );
    }

    @Test
    void createKeyPersistsRequestAndTransactionReferences() {
        Customer customer = new Customer();
        IdempotencyKey key = new IdempotencyKey();
        when(idempotencyKeyRepository.save(any(IdempotencyKey.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        IdempotencyKey saved = idempotencyService.createKey(
                customer, "request-1", "hash", null
        );

        assertEquals(customer, saved.getCustomer());
        assertEquals("request-1", saved.getIdempotencyKey());
        assertEquals("hash", saved.getRequestHash());
        verify(idempotencyKeyRepository).save(any(IdempotencyKey.class));
    }
}
