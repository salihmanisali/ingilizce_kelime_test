package com.kelime.dto;

import jakarta.validation.constraints.NotBlank;
import java.time.LocalDate;

public record BulkWordRequest(
        @NotBlank(message = "Kelime listesi boş olamaz")
        String text,

        LocalDate startDate,

        boolean autoSplitByDay
) {
}
