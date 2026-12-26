package com.kelime.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record PackRequest(
        @NotBlank(message = "Paket adı boş olamaz")
        @Size(max = 100, message = "Paket adı en fazla 100 karakter olabilir")
        String name,

        @Size(max = 16, message = "Emoji en fazla 16 karakter olabilir")
        String emoji,

        Integer displayOrder
) {
}
