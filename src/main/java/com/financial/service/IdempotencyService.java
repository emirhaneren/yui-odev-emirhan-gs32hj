
package com.financial.service;

import com.financial.dto.DepositRequest;
import com.financial.dto.IdempotencyClaim;
import com.financial.entity.IdempotencyKey;
import com.financial.entity.Customer;
import com.financial.entity.FinancialTransaction;
import com.financial.repository.IdempotencyKeyRepository;
import jakarta.transaction.Transactional;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.UUID;

@Service
public class IdempotencyService {

    private final IdempotencyKeyRepository idempotencyKeyRepository;

    public IdempotencyService(
            IdempotencyKeyRepository idempotencyKeyRepository
    ) {
        this.idempotencyKeyRepository = idempotencyKeyRepository;
    }

    public String generateHash(String requestData) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");

            byte[] hash = digest.digest(
                    requestData.getBytes(StandardCharsets.UTF_8)
            );

            return HexFormat.of().formatHex(hash);

        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException(
                    "SHA-256 algorithm is not available",
                    exception
            );
        }
    }

    public IdempotencyKey findExisting(
            UUID customerId,
            String idempotencyKey
    ) {
        return idempotencyKeyRepository
                .findByCustomerIdAndIdempotencyKey(
                        customerId,
                        idempotencyKey
                )
                .orElse(null);
    }

    public void validateRequestHash(
            IdempotencyKey existingKey,
            String requestHash
    ) {
        if (!existingKey.getRequestHash().equals(requestHash)) {
            throw new IllegalArgumentException(
                    "Idempotency key was already used with a different request"
            );
        }
    }

    public IdempotencyKey createKey(
            Customer customer,
            String key,
            String requestHash,
            FinancialTransaction transaction
    ) {
        IdempotencyKey idempotencyKey = new IdempotencyKey();

        idempotencyKey.setCustomer(customer);
        idempotencyKey.setIdempotencyKey(key);
        idempotencyKey.setRequestHash(requestHash);
        idempotencyKey.setTransaction(transaction);

        return idempotencyKeyRepository.save(idempotencyKey);
    }


    @Transactional
    public IdempotencyClaim claimKey(
            UUID customerId,
            String key,
            String requestHash
    ) {
        int inserted = idempotencyKeyRepository.insertIfAbsent(
                UUID.randomUUID(),
                customerId,
                key,
                requestHash
        );

        IdempotencyKey savedKey = idempotencyKeyRepository
                .findByCustomerIdAndIdempotencyKey(customerId, key)
                .orElseThrow(() ->
                        new IllegalStateException(
                                "Idempotency key could not be retrieved"
                        ));

        return new IdempotencyClaim(savedKey, inserted == 1);
    }

    public void linkTransaction(
            IdempotencyKey key,
            FinancialTransaction transaction
    ) {
        key.setTransaction(transaction);
        idempotencyKeyRepository.save(key);
    }
}
