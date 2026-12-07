
package com.financial.dto;

import com.financial.entity.IdempotencyKey;

public record IdempotencyClaim(
        IdempotencyKey key,
        boolean newlyCreated
) {
}
