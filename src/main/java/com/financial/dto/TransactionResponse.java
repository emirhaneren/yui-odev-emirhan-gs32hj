
package com.financial.dto;

import com.financial.entity.TransactionStatus;
import com.financial.entity.TransactionType;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;

public record TransactionResponse(
        UUID id,
        String transactionNo,
        TransactionType transactionType,
        TransactionStatus status,
        UUID sourceAccountId,
        UUID destinationAccountId,
        String currencyCode,
        BigDecimal amount,
        String description,
        LocalDateTime createdAt,
        LocalDateTime completedAt
) {
}
