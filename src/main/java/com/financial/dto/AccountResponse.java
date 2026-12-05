package com.financial.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;

public record AccountResponse(
        UUID id,
        String accountNumber,
        UUID customerId,
        String currencyCode,
        BigDecimal balance,
        String accountType,
        String status,
        LocalDateTime createdAt
) {
}