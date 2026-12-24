package com.kelime.dto;

import java.time.LocalDate;

public record DateSummary(
        LocalDate date,
        long count,
        boolean today
) {
}
