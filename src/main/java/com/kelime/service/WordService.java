package com.kelime.service;

import com.kelime.config.CacheConfig;
import com.kelime.dto.BulkWordRequest;
import com.kelime.dto.PackRequest;
import com.kelime.dto.PackSummary;
import com.kelime.dto.WordDto;
import com.kelime.dto.WordRequest;
import com.kelime.model.Word;
import com.kelime.model.WordPack;
import com.kelime.repository.WordPackRepository;
import com.kelime.repository.WordRepository;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

@Service
public class WordService {

    private final WordPackRepository wordPackRepository;
    private final WordRepository wordRepository;
    private final CacheManager cacheManager;

    public WordService(WordPackRepository wordPackRepository,
                       WordRepository wordRepository,
                       CacheManager cacheManager) {
        this.wordPackRepository = wordPackRepository;
        this.wordRepository = wordRepository;
        this.cacheManager = cacheManager;
    }

    @Cacheable(value = CacheConfig.PACKS, key = "'all'")
    public List<PackSummary> getAllPacks() {
        List<WordPack> packs = wordPackRepository.findAllByOrderByDisplayOrderAscIdAsc();
        Map<Long, Long> counts = new HashMap<>();
        for (Object[] row : wordRepository.findWordCountsByPack()) {
            counts.put(((Number) row[0]).longValue(), ((Number) row[1]).longValue());
        }
        List<PackSummary> result = new ArrayList<>();
        for (WordPack p : packs) {
            result.add(new PackSummary(
                    p.getId(),
                    p.getName(),
                    p.getEmoji(),
                    p.getDisplayOrder(),
                    counts.getOrDefault(p.getId(), 0L)
            ));
        }
        return result;
    }

    @Cacheable(value = CacheConfig.WORDS_BY_PACK, key = "#packId")
    public List<WordDto> getWordsByPack(Long packId) {
        if (!wordPackRepository.existsById(packId)) {
            throw new NoSuchElementException("Paket bulunamadı: " + packId);
        }
        return wordRepository.findByPackIdOrderByIdAsc(packId)
                .stream()
                .map(WordDto::from)
                .toList();
    }

    public List<WordDto> getReviewWords(int limit) {
        int safeLimit = Math.max(1, Math.min(limit, 50));
        List<Word> pool = new ArrayList<>(wordRepository.findAllByOrderByIdAsc());
        Collections.shuffle(pool);
        if (pool.size() > safeLimit) {
            pool = pool.subList(0, safeLimit);
        }
        return pool.stream().map(WordDto::from).toList();
    }

    public List<WordDto> getAllWordsForAdmin(Long packId) {
        List<Word> words = packId != null
                ? wordRepository.findByPackIdOrderByIdAsc(packId)
                : wordRepository.findAllByOrderByPackDisplayOrderAscPackIdAscIdAsc();
        return words.stream().map(WordDto::from).toList();
    }

    public WordPack getPackOrThrow(Long packId) {
        return wordPackRepository.findById(packId)
                .orElseThrow(() -> new NoSuchElementException("Paket bulunamadı: " + packId));
    }

    // --- Pack Admin Operations ---

    @Transactional
    @CacheEvict(value = {CacheConfig.PACKS, CacheConfig.WORDS_BY_PACK, CacheConfig.REVIEW_POOL}, allEntries = true)
    public PackSummary createPack(PackRequest request) {
        String name = request.name().trim();
        if (wordPackRepository.existsByNameIgnoreCase(name)) {
            throw new IllegalArgumentException("Bu isimde bir paket zaten var: " + name);
        }
        int order = request.displayOrder() != null
                ? request.displayOrder()
                : (int) wordPackRepository.count() + 1;
        WordPack saved = wordPackRepository.save(new WordPack(name, normalizeEmoji(request.emoji()), order));
        return new PackSummary(saved.getId(), saved.getName(), saved.getEmoji(), saved.getDisplayOrder(), 0L);
    }

    @Transactional
    @CacheEvict(value = {CacheConfig.PACKS, CacheConfig.WORDS_BY_PACK, CacheConfig.REVIEW_POOL}, allEntries = true)
    public PackSummary updatePack(Long id, PackRequest request) {
        WordPack pack = getPackOrThrow(id);
        pack.setName(request.name().trim());
        pack.setEmoji(normalizeEmoji(request.emoji()));
        if (request.displayOrder() != null) {
            pack.setDisplayOrder(request.displayOrder());
        }
        WordPack saved = wordPackRepository.save(pack);
        long count = wordRepository.countByPackId(saved.getId());
        return new PackSummary(saved.getId(), saved.getName(), saved.getEmoji(), saved.getDisplayOrder(), count);
    }

    @Transactional
    @CacheEvict(value = {CacheConfig.PACKS, CacheConfig.WORDS_BY_PACK, CacheConfig.REVIEW_POOL}, allEntries = true)
    public void deletePack(Long id) {
        if (!wordPackRepository.existsById(id)) {
            throw new NoSuchElementException("Paket bulunamadı: " + id);
        }
        wordRepository.deleteByPackId(id);
        wordPackRepository.deleteById(id);
    }

    // --- Word Admin Operations ---

    @Transactional
    @CacheEvict(value = {CacheConfig.PACKS, CacheConfig.WORDS_BY_PACK, CacheConfig.REVIEW_POOL}, allEntries = true)
    public WordDto createWord(WordRequest request) {
        WordPack pack = getPackOrThrow(request.packId());
        Word word = new Word(
                request.english().trim(),
                request.turkish().trim(),
                normalizeEmoji(request.emoji()),
                pack
        );
        return WordDto.from(wordRepository.save(word));
    }

    @Transactional
    @CacheEvict(value = {CacheConfig.PACKS, CacheConfig.WORDS_BY_PACK, CacheConfig.REVIEW_POOL}, allEntries = true)
    public List<WordDto> createBulkWords(BulkWordRequest request) {
        WordPack pack = getPackOrThrow(request.packId());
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
            toSave.add(new Word(english, turkish, emoji, pack));
        }

        if (toSave.isEmpty()) {
            throw new IllegalArgumentException(
                    "Geçerli kelime bulunamadı. Her satırı 'ingilizce = türkçe' biçiminde yazın."
            );
        }

        return wordRepository.saveAll(toSave).stream().map(WordDto::from).toList();
    }

    @Transactional
    @CacheEvict(value = {CacheConfig.PACKS, CacheConfig.WORDS_BY_PACK, CacheConfig.REVIEW_POOL}, allEntries = true)
    public WordDto updateWord(Long id, WordRequest request) {
        Word word = wordRepository.findById(id)
                .orElseThrow(() -> new NoSuchElementException("Kelime bulunamadı: " + id));
        WordPack pack = getPackOrThrow(request.packId());
        word.setEnglish(request.english().trim());
        word.setTurkish(request.turkish().trim());
        word.setEmoji(normalizeEmoji(request.emoji()));
        word.setPack(pack);
        return WordDto.from(wordRepository.save(word));
    }

    @Transactional
    @CacheEvict(value = {CacheConfig.PACKS, CacheConfig.WORDS_BY_PACK, CacheConfig.REVIEW_POOL}, allEntries = true)
    public void deleteWord(Long id) {
        if (!wordRepository.existsById(id)) {
            throw new NoSuchElementException("Kelime bulunamadı: " + id);
        }
        wordRepository.deleteById(id);
    }

    public List<String> evictAllCaches() {
        List<String> cleared = new ArrayList<>();
        for (String name : cacheManager.getCacheNames()) {
            Cache cache = cacheManager.getCache(name);
            if (cache != null) {
                cache.clear();
                cleared.add(name);
            }
        }
        return cleared;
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
