package com.kelime.dto;

public record PackSummary(
        Long id,
        String name,
        String emoji,
        Integer displayOrder,
        long wordCount
) {
}
