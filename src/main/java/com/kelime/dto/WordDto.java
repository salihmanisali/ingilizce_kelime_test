package com.kelime.dto;

import com.kelime.model.Word;

public record WordDto(
        Long id,
        String english,
        String turkish,
        String emoji,
        Long packId,
        String packName
) {
    public static WordDto from(Word w) {
        return new WordDto(
                w.getId(),
                w.getEnglish(),
                w.getTurkish(),
                w.getEmoji(),
                w.getPack().getId(),
                w.getPack().getName()
        );
    }
}
