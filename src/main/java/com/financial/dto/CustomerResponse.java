package com.financial.dto;

import java.util.UUID;
import java.time.LocalDateTime;

public record CustomerResponse (
        UUID id,
        String firstName,
        String lastName,
        String email,
        LocalDateTime createdAt
) {
}