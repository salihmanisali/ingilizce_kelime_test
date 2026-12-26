package com.kelime.config;

import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.cache.concurrent.ConcurrentMapCacheManager;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
@EnableCaching
public class CacheConfig {

    public static final String PACKS = "packs";
    public static final String WORDS_BY_PACK = "wordsByPack";
    public static final String REVIEW_POOL = "reviewPool";

    @Bean
    public CacheManager cacheManager() {
        return new ConcurrentMapCacheManager(PACKS, WORDS_BY_PACK, REVIEW_POOL);
    }
}
