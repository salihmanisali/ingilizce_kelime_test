package com.kelime.repository;

import com.kelime.config.CacheConfig;
import com.kelime.model.Word;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.time.LocalDate;
import java.util.List;

public interface WordRepository extends JpaRepository<Word, Long> {

    List<Word> findByStudyDateOrderByIdAsc(LocalDate studyDate);

    @Cacheable(value = CacheConfig.REVIEW_POOL, key = "#date")
    List<Word> findByStudyDateLessThanEqualOrderByStudyDateDescIdAsc(LocalDate date);

    List<Word> findAllByOrderByStudyDateDescIdAsc();

    long countByStudyDate(LocalDate studyDate);

    @Query("SELECT w.studyDate, COUNT(w) FROM Word w WHERE w.studyDate <= :maxDate GROUP BY w.studyDate ORDER BY w.studyDate DESC")
    List<Object[]> findDateCountsUpTo(LocalDate maxDate);

    @Query("SELECT w.studyDate, COUNT(w) FROM Word w GROUP BY w.studyDate ORDER BY w.studyDate DESC")
    List<Object[]> findAllDateCounts();
}
