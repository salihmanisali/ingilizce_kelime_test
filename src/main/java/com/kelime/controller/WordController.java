package com.kelime.controller;

import com.kelime.dto.BulkWordRequest;
import com.kelime.dto.PackRequest;
import com.kelime.dto.PackSummary;
import com.kelime.dto.WordDto;
import com.kelime.dto.WordRequest;
import com.kelime.service.WordService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api")
public class WordController {

    private final WordService wordService;

    public WordController(WordService wordService) {
        this.wordService = wordService;
    }

    // --- Public endpoints (cached) ---

    @GetMapping("/packs")
    public List<PackSummary> getAllPacks() {
        return wordService.getAllPacks();
    }

    @GetMapping("/packs/{packId}/words")
    public List<WordDto> getWordsByPack(@PathVariable Long packId) {
        return wordService.getWordsByPack(packId);
    }

    @GetMapping("/words/review")
    public List<WordDto> getReviewWords(@RequestParam(defaultValue = "10") int limit) {
        return wordService.getReviewWords(limit);
    }

    // --- Admin endpoints (protected by X-Admin-Password header) ---

    @PostMapping("/admin/auth/verify")
    public Map<String, Object> verifyAdmin() {
        return Map.of("authenticated", true);
    }

    @PostMapping("/admin/cache/evict")
    public Map<String, Object> evictAllCaches() {
        List<String> cleared = wordService.evictAllCaches();
        return Map.of(
                "cleared", cleared,
                "message", "Tüm önbellekler temizlendi."
        );
    }

    @GetMapping("/admin/packs")
    public List<PackSummary> getAllPacksAdmin() {
        return wordService.getAllPacks();
    }

    @PostMapping("/admin/packs")
    @ResponseStatus(HttpStatus.CREATED)
    public PackSummary createPack(@Valid @RequestBody PackRequest request) {
        return wordService.createPack(request);
    }

    @PutMapping("/admin/packs/{id}")
    public PackSummary updatePack(@PathVariable Long id, @Valid @RequestBody PackRequest request) {
        return wordService.updatePack(id, request);
    }

    @DeleteMapping("/admin/packs/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deletePack(@PathVariable Long id) {
        wordService.deletePack(id);
    }

    @GetMapping("/admin/words")
    public List<WordDto> getAllWordsAdmin(@RequestParam(required = false) Long packId) {
        return wordService.getAllWordsForAdmin(packId);
    }

    @PostMapping("/admin/words")
    @ResponseStatus(HttpStatus.CREATED)
    public WordDto createWord(@Valid @RequestBody WordRequest request) {
        return wordService.createWord(request);
    }

    @PostMapping("/admin/words/bulk")
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, Object> createBulkWords(@Valid @RequestBody BulkWordRequest request) {
        List<WordDto> saved = wordService.createBulkWords(request);
        return Map.of(
                "addedCount", saved.size(),
                "words", saved
        );
    }

    @PutMapping("/admin/words/{id}")
    public WordDto updateWord(@PathVariable Long id, @Valid @RequestBody WordRequest request) {
        return wordService.updateWord(id, request);
    }

    @DeleteMapping("/admin/words/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteWord(@PathVariable Long id) {
        wordService.deleteWord(id);
    }
}
