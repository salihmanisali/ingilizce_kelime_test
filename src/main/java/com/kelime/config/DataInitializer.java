package com.kelime.config;

import com.kelime.model.Word;
import com.kelime.repository.WordRepository;
import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.util.List;

@Component
public class DataInitializer implements CommandLineRunner {

    private final WordRepository wordRepository;

    public DataInitializer(WordRepository wordRepository) {
        this.wordRepository = wordRepository;
    }

    @Override
    public void run(String... args) {
        if (wordRepository.count() > 0) {
            return;
        }

        LocalDate today = LocalDate.now();
        LocalDate yesterday = today.minusDays(1);
        LocalDate twoDaysAgo = today.minusDays(2);

        List<Word> initialWords = List.of(
                // Bugün - Hayvanlar (10 kelime)
                new Word("cat", "kedi", "🐱", today),
                new Word("dog", "köpek", "🐶", today),
                new Word("bird", "kuş", "🐦", today),
                new Word("fish", "balık", "🐟", today),
                new Word("rabbit", "tavşan", "🐰", today),
                new Word("lion", "aslan", "🦁", today),
                new Word("elephant", "fil", "🐘", today),
                new Word("monkey", "maymun", "🐵", today),
                new Word("butterfly", "kelebek", "🦋", today),
                new Word("turtle", "kaplumbağa", "🐢", today),

                // Dün - Meyveler ve Yiyecekler (10 kelime)
                new Word("apple", "elma", "🍎", yesterday),
                new Word("banana", "muz", "🍌", yesterday),
                new Word("orange", "portakal", "🍊", yesterday),
                new Word("strawberry", "çilek", "🍓", yesterday),
                new Word("grape", "üzüm", "🍇", yesterday),
                new Word("watermelon", "karpuz", "🍉", yesterday),
                new Word("milk", "süt", "🥛", yesterday),
                new Word("bread", "ekmek", "🍞", yesterday),
                new Word("egg", "yumurta", "🥚", yesterday),
                new Word("water", "su", "💧", yesterday),

                // 2 Gün Önce - Renkler ve Doğa (10 kelime)
                new Word("sun", "güneş", "☀️", twoDaysAgo),
                new Word("moon", "ay", "🌙", twoDaysAgo),
                new Word("star", "yıldız", "⭐", twoDaysAgo),
                new Word("tree", "ağaç", "🌳", twoDaysAgo),
                new Word("flower", "çiçek", "🌸", twoDaysAgo),
                new Word("red", "kırmızı", "🔴", twoDaysAgo),
                new Word("blue", "mavi", "🔵", twoDaysAgo),
                new Word("green", "yeşil", "🟢", twoDaysAgo),
                new Word("yellow", "sarı", "🟡", twoDaysAgo),
                new Word("rainbow", "gökkuşağı", "🌈", twoDaysAgo)
        );

        wordRepository.saveAll(initialWords);
    }
}
