package com.kelime.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record WordRequest(
        @NotBlank(message = "İngilizce kelime boş olamaz")
        @Size(max = 120, message = "İngilizce kelime en fazla 120 karakter olabilir")
        String english,

        @NotBlank(message = "Türkçe karşılık boş olamaz")
        @Size(max = 120, message = "Türkçe karşılık en fazla 120 karakter olabilir")
        String turkish,

        @Size(max = 16, message = "Emoji en fazla 16 karakter olabilir")
        String emoji,

        @NotNull(message = "Paket seçilmelidir")
        Long packId
) {
}
