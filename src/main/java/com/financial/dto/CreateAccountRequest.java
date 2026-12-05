package com.financial.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

import java.util.UUID;

public record CreateAccountRequest (
        @NotNull(message = "Müşteri ID boş olamaz")
        UUID customerId,

        @NotBlank(message = "Para birimi boş olamaz")
        @Pattern(regexp = "TRY|USD|EUR",
        message = "Desteklenmeyen para birimi")
        String currencyCode

) {
}