package com.financial.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CreateCustomerRequest(

        @NotBlank(message = "Ad boş olamaz")
        @Size(max = 100)
        String firstName,

        @NotBlank(message = "Soyad boş olamaz")
        @Size(max = 100)
        String lastName,

        @NotBlank(message = "E-posta boş olamaz")
        @Email(message = "Geçerli bir e-posta adresi giriniz")
        @Size(max = 255)
        String email

) {
}
