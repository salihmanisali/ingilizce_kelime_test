package com.kelime.service;

import com.kelime.config.CacheConfig;
import com.kelime.dto.BulkWordRequest;
import com.kelime.dto.DateSummary;
import com.kelime.dto.WordRequest;
import com.kelime.model.Word;
import com.kelime.repository.WordRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.NoSuchElementException;

@Service
public class WordService {

    private final WordRepository wordRepository;
    private final int dailyWordLimit;

    public WordService(WordRepository wordRepository,
                       @Value("${app.daily-word-limit:10}") int dailyWordLimit) {
        this.wordRepository = wordRepository;
        this.dailyWordLimit = dailyWordLimit;
    }

    @Cacheable(value = CacheConfig.WORDS_BY_DATE, key = "T(java.time.LocalDate).now()")
    public List<Word> getTodayWords() {
        return fetchWordsByDate(LocalDate.now());
    }

    @Cacheable(value = CacheConfig.WORDS_BY_DATE, key = "#date")
    public List<Word> getWordsByDate(LocalDate date) {
        return fetchWordsByDate(date);
    }

    private List<Word> fetchWordsByDate(LocalDate date) {
        List<Word> words = wordRepository.findByStudyDateOrderByIdAsc(date);
        if (words.size() > dailyWordLimit) {
            return new ArrayList<>(words.subList(0, dailyWordLimit));
        }
        return words;
    }

    @Cacheable(value = CacheConfig.AVAILABLE_DATES, key = "T(java.time.LocalDate).now()")
    public List<DateSummary> getAvailableDates() {
        LocalDate today = LocalDate.now();
        List<Object[]> rows = wordRepository.findDateCountsUpTo(today);
        List<DateSummary> result = new ArrayList<>();
        for (Object[] row : rows) {
            LocalDate date = (LocalDate) row[0];
            long count = Math.min(((Number) row[1]).longValue(), dailyWordLimit);
            result.add(new DateSummary(date, count, date.equals(today)));
        }
        return result;
    }

    public List<Word> getReviewWords(int limit) {
        int safeLimit = Math.max(1, Math.min(limit, 50));
        List<Word> pool = new ArrayList<>(
                wordRepository.findByStudyDateLessThanEqualOrderByStudyDateDescIdAsc(LocalDate.now())
        );
        Collections.shuffle(pool);
        if (pool.size() > safeLimit) {
            return pool.subList(0, safeLimit);
        }
        return pool;
    }

    public List<Word> getAllWordsForAdmin(LocalDate dateFilter) {
        if (dateFilter != null) {
            return wordRepository.findByStudyDateOrderByIdAsc(dateFilter);
        }
        return wordRepository.findAllByOrderByStudyDateDescIdAsc();
    }

    public List<DateSummary> getAllDatesForAdmin() {
        LocalDate today = LocalDate.now();
        List<Object[]> rows = wordRepository.findAllDateCounts();
        List<DateSummary> result = new ArrayList<>();
        for (Object[] row : rows) {
            LocalDate date = (LocalDate) row[0];
            long count = ((Number) row[1]).longValue();
            result.add(new DateSummary(date, count, date.equals(today)));
        }
        return result;
    }

    @Transactional
    @CacheEvict(value = {CacheConfig.WORDS_BY_DATE, CacheConfig.AVAILABLE_DATES, CacheConfig.REVIEW_POOL}, allEntries = true)
    public Word createWord(WordRequest request) {
        Word word = new Word(
                request.english().trim(),
                request.turkish().trim(),
                normalizeEmoji(request.emoji()),
                request.studyDate() != null ? request.studyDate() : LocalDate.now()
        );
        return wordRepository.save(word);
    }

    @Transactional
    @CacheEvict(value = {CacheConfig.WORDS_BY_DATE, CacheConfig.AVAILABLE_DATES, CacheConfig.REVIEW_POOL}, allEntries = true)
    public List<Word> createBulkWords(BulkWordRequest request) {
        LocalDate currentDate = request.startDate() != null ? request.startDate() : LocalDate.now();
        long currentDayCount = wordRepository.countByStudyDate(currentDate);

        String[] lines = request.text().split("\\r?\\n");
        List<Word> toSave = new ArrayList<>();

        for (String rawLine : lines) {
            String line = rawLine.trim();
            if (line.isEmpty()) {
                continue;
            }
            String[] parts = splitPair(line);
            if (parts == null) {
                continue;
            }
            String english = parts[0].trim();
            String turkish = parts[1].trim();
            String emoji = parts.length >= 3 ? normalizeEmoji(parts[2]) : null;

            if (english.isEmpty() || turkish.isEmpty()) {
                continue;
            }

            if (request.autoSplitByDay()) {
                while (currentDayCount >= dailyWordLimit) {
                    currentDate = currentDate.plusDays(1);
                    currentDayCount = wordRepository.countByStudyDate(currentDate);
                }
            }

            toSave.add(new Word(english, turkish, emoji, currentDate));
            currentDayCount++;
        }

        if (toSave.isEmpty()) {
            throw new IllegalArgumentException(
                    "Geçerli kelime bulunamadı. Her satırı 'ingilizce = türkçe' biçiminde yazın."
            );
        }

        return wordRepository.saveAll(toSave);
    }

    @Transactional
    @CacheEvict(value = {CacheConfig.WORDS_BY_DATE, CacheConfig.AVAILABLE_DATES, CacheConfig.REVIEW_POOL}, allEntries = true)
    public Word updateWord(Long id, WordRequest request) {
        Word word = wordRepository.findById(id)
                .orElseThrow(() -> new NoSuchElementException("Kelime bulunamadı: " + id));
        word.setEnglish(request.english().trim());
        word.setTurkish(request.turkish().trim());
        word.setEmoji(normalizeEmoji(request.emoji()));
        if (request.studyDate() != null) {
            word.setStudyDate(request.studyDate());
        }
        return wordRepository.save(word);
    }

    @Transactional
    @CacheEvict(value = {CacheConfig.WORDS_BY_DATE, CacheConfig.AVAILABLE_DATES, CacheConfig.REVIEW_POOL}, allEntries = true)
    public void deleteWord(Long id) {
        if (!wordRepository.existsById(id)) {
            throw new NoSuchElementException("Kelime bulunamadı: " + id);
        }
        wordRepository.deleteById(id);
    }

    private String normalizeEmoji(String emoji) {
        if (emoji == null || emoji.trim().isEmpty()) {
            return null;
        }
        return emoji.trim();
    }

    private String[] splitPair(String line) {
        String[] separators = {"=", " - ", ":", ";", "\t", ","};
        for (String sep : separators) {
            int idx = line.indexOf(sep);
            if (idx > 0) {
                String left = line.substring(0, idx);
                String right = line.substring(idx + sep.length());
                // Optional third part with same separator for emoji (e.g. apple = elma = 🍎)
                int secondIdx = right.indexOf(sep);
                if (secondIdx > 0) {
                    return new String[]{left, right.substring(0, secondIdx), right.substring(secondIdx + sep.length())};
                }
                return new String[]{left, right};
            }
        }
        return null;
    }
}
