package com.kelime.repository;

import com.kelime.config.CacheConfig;
import com.kelime.model.Word;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;

public interface WordRepository extends JpaRepository<Word, Long> {

    List<Word> findByPackIdOrderByIdAsc(Long packId);

    List<Word> findAllByOrderByPackDisplayOrderAscPackIdAscIdAsc();

    @Cacheable(value = CacheConfig.REVIEW_POOL, key = "'all'")
    List<Word> findAllByOrderByIdAsc();

    long countByPackId(Long packId);

    void deleteByPackId(Long packId);

    @Query("SELECT w.pack.id, COUNT(w) FROM Word w GROUP BY w.pack.id")
    List<Object[]> findWordCountsByPack();
}
