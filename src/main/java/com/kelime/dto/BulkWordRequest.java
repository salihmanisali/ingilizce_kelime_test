package com.kelime.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public record BulkWordRequest(
        @NotBlank(message = "Kelime listesi boş olamaz")
        String text,

        @NotNull(message = "Paket seçilmelidir")
        Long packId
) {
}
