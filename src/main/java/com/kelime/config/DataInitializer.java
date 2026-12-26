package com.kelime.config;

import com.kelime.model.Word;
import com.kelime.model.WordPack;
import com.kelime.repository.WordPackRepository;
import com.kelime.repository.WordRepository;
import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
public class DataInitializer implements CommandLineRunner {

    private final WordPackRepository wordPackRepository;
    private final WordRepository wordRepository;

    public DataInitializer(WordPackRepository wordPackRepository, WordRepository wordRepository) {
        this.wordPackRepository = wordPackRepository;
        this.wordRepository = wordRepository;
    }

    @Override
    public void run(String... args) {
        if (wordPackRepository.count() > 0) {
            return;
        }

        WordPack days = wordPackRepository.save(new WordPack("Haftanın Günleri", "📅", 1));
        WordPack months = wordPackRepository.save(new WordPack("Aylar", "🗓️", 2));
        WordPack animals = wordPackRepository.save(new WordPack("Hayvanlar", "🐾", 3));
        WordPack fruits = wordPackRepository.save(new WordPack("Meyveler ve Yiyecekler", "🍎", 4));
        WordPack colors = wordPackRepository.save(new WordPack("Renkler ve Doğa", "🌈", 5));

        List<Word> initialWords = List.of(
                // Haftanın Günleri (7 kelime)
                new Word("Monday", "Pazartesi", "1️⃣", days),
                new Word("Tuesday", "Salı", "2️⃣", days),
                new Word("Wednesday", "Çarşamba", "3️⃣", days),
                new Word("Thursday", "Perşembe", "4️⃣", days),
                new Word("Friday", "Cuma", "5️⃣", days),
                new Word("Saturday", "Cumartesi", "6️⃣", days),
                new Word("Sunday", "Pazar", "7️⃣", days),

                // Aylar (12 kelime)
                new Word("January", "Ocak", "❄️", months),
                new Word("February", "Şubat", "⛄", months),
                new Word("March", "Mart", "🌱", months),
                new Word("April", "Nisan", "🌧️", months),
                new Word("May", "Mayıs", "🌸", months),
                new Word("June", "Haziran", "☀️", months),
                new Word("July", "Temmuz", "🏖️", months),
                new Word("August", "Ağustos", "🍉", months),
                new Word("September", "Eylül", "🎒", months),
                new Word("October", "Ekim", "🍂", months),
                new Word("November", "Kasım", "🍁", months),
                new Word("December", "Aralık", "🎄", months),

                // Hayvanlar (10 kelime)
                new Word("cat", "kedi", "🐱", animals),
                new Word("dog", "köpek", "🐶", animals),
                new Word("bird", "kuş", "🐦", animals),
                new Word("fish", "balık", "🐟", animals),
                new Word("rabbit", "tavşan", "🐰", animals),
                new Word("lion", "aslan", "🦁", animals),
                new Word("elephant", "fil", "🐘", animals),
                new Word("monkey", "maymun", "🐵", animals),
                new Word("butterfly", "kelebek", "🦋", animals),
                new Word("turtle", "kaplumbağa", "🐢", animals),

                // Meyveler ve Yiyecekler (10 kelime)
                new Word("apple", "elma", "🍎", fruits),
                new Word("banana", "muz", "🍌", fruits),
                new Word("orange", "portakal", "🍊", fruits),
                new Word("strawberry", "çilek", "🍓", fruits),
                new Word("grape", "üzüm", "🍇", fruits),
                new Word("watermelon", "karpuz", "🍉", fruits),
                new Word("milk", "süt", "🥛", fruits),
                new Word("bread", "ekmek", "🍞", fruits),
                new Word("egg", "yumurta", "🥚", fruits),
                new Word("water", "su", "💧", fruits),

                // Renkler ve Doğa (10 kelime)
                new Word("sun", "güneş", "☀️", colors),
                new Word("moon", "ay", "🌙", colors),
                new Word("star", "yıldız", "⭐", colors),
                new Word("tree", "ağaç", "🌳", colors),
                new Word("flower", "çiçek", "🌸", colors),
                new Word("red", "kırmızı", "🔴", colors),
                new Word("blue", "mavi", "🔵", colors),
                new Word("green", "yeşil", "🟢", colors),
                new Word("yellow", "sarı", "🟡", colors),
                new Word("rainbow", "gökkuşağı", "🌈", colors)
        );

        wordRepository.saveAll(initialWords);
    }
}
