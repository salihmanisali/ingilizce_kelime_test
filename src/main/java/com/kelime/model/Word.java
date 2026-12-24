package com.kelime.model;

import jakarta.persistence.*;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Entity
@Table(name = "words", indexes = {
        @Index(name = "idx_words_study_date", columnList = "studyDate")
})
public class Word {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 120)
    private String english;

    @Column(nullable = false, length = 120)
    private String turkish;

    @Column(length = 16)
    private String emoji;

    @Column(nullable = false)
    private LocalDate studyDate;

    @Column(nullable = false, updatable = false)
    private LocalDateTime createdAt;

    public Word() {
    }

    public Word(String english, String turkish, String emoji, LocalDate studyDate) {
        this.english = english;
        this.turkish = turkish;
        this.emoji = emoji;
        this.studyDate = studyDate;
    }

    @PrePersist
    protected void onCreate() {
        if (this.createdAt == null) {
            this.createdAt = LocalDateTime.now();
        }
        if (this.studyDate == null) {
            this.studyDate = LocalDate.now();
        }
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getEnglish() {
        return english;
    }

    public void setEnglish(String english) {
        this.english = english;
    }

    public String getTurkish() {
        return turkish;
    }

    public void setTurkish(String turkish) {
        this.turkish = turkish;
    }

    public String getEmoji() {
        return emoji;
    }

    public void setEmoji(String emoji) {
        this.emoji = emoji;
    }

    public LocalDate getStudyDate() {
        return studyDate;
    }

    public void setStudyDate(LocalDate studyDate) {
        this.studyDate = studyDate;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }
}
