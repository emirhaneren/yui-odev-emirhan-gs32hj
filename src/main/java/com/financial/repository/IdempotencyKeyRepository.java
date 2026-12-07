
package com.financial.repository;

import com.financial.entity.IdempotencyKey;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

public interface IdempotencyKeyRepository
        extends JpaRepository<IdempotencyKey, UUID> {

    Optional<IdempotencyKey> findByCustomerIdAndIdempotencyKey(
            UUID customerId,
            String idempotencyKey
    );

    @Modifying
    @Query(value = """
            INSERT INTO idempotency_keys
                (id, customer_id, idempotency_key, request_hash, created_at)
            VALUES
                (:id, :customerId, :key, :requestHash, NOW())
            ON CONFLICT (customer_id, idempotency_key) DO NOTHING
            """, nativeQuery = true)
    int insertIfAbsent(
            @Param("id") UUID id,
            @Param("customerId") UUID customerId,
            @Param("key") String key,
            @Param("requestHash") String requestHash
    );
}
