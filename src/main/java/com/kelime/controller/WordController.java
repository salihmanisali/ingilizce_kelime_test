package com.kelime.controller;

import com.kelime.dto.BulkWordRequest;
import com.kelime.dto.DateSummary;
import com.kelime.dto.WordRequest;
import com.kelime.model.Word;
import com.kelime.service.WordService;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api")
public class WordController {

    private final WordService wordService;

    public WordController(WordService wordService) {
        this.wordService = wordService;
    }

    // --- Public endpoints (for children & public users) ---

    @GetMapping("/words/today")
    public List<Word> getTodayWords() {
        return wordService.getTodayWords();
    }

    @GetMapping("/words/date/{date}")
    public List<Word> getWordsByDate(
            @PathVariable @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return wordService.getWordsByDate(date);
    }

    @GetMapping("/words/dates")
    public List<DateSummary> getAvailableDates() {
        return wordService.getAvailableDates();
    }

    @GetMapping("/words/review")
    public List<Word> getReviewWords(@RequestParam(defaultValue = "10") int limit) {
        return wordService.getReviewWords(limit);
    }

    // --- Admin endpoints (protected by X-Admin-Password header) ---

    @PostMapping("/admin/auth/verify")
    public Map<String, Object> verifyAdmin() {
        return Map.of("authenticated", true);
    }

    @GetMapping("/admin/words")
    public List<Word> getAllWordsAdmin(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return wordService.getAllWordsForAdmin(date);
    }

    @GetMapping("/admin/dates")
    public List<DateSummary> getAllDatesAdmin() {
        return wordService.getAllDatesForAdmin();
    }

    @PostMapping("/admin/words")
    @ResponseStatus(HttpStatus.CREATED)
    public Word createWord(@Valid @RequestBody WordRequest request) {
        return wordService.createWord(request);
    }

    @PostMapping("/admin/words/bulk")
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, Object> createBulkWords(@Valid @RequestBody BulkWordRequest request) {
        List<Word> saved = wordService.createBulkWords(request);
        return Map.of(
                "addedCount", saved.size(),
                "words", saved
        );
    }

    @PutMapping("/admin/words/{id}")
    public Word updateWord(@PathVariable Long id, @Valid @RequestBody WordRequest request) {
        return wordService.updateWord(id, request);
    }

    @DeleteMapping("/admin/words/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteWord(@PathVariable Long id) {
        wordService.deleteWord(id);
    }
}
