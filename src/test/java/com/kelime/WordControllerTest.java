package com.kelime;

import com.kelime.config.AdminAuthInterceptor;
import com.kelime.config.CacheConfig;
import com.kelime.repository.WordRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.cache.CacheManager;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDate;

import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:testdb;DB_CLOSE_DELAY=-1",
        "app.admin.password=testpass"
})
class WordControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private WordRepository wordRepository;

    @Autowired
    private CacheManager cacheManager;

    @Test
    void publicEndpointsReturnTodayAndPreviousDays() throws Exception {
        mockMvc.perform(get("/api/words/today"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(10)));

        mockMvc.perform(get("/api/words/dates"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(greaterThanOrEqualTo(3))))
                .andExpect(jsonPath("$[0].today", is(true)));

        mockMvc.perform(get("/api/words/review").param("limit", "10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(10)));
    }

    @Test
    void adminEndpointRejectsWithoutValidPassword() throws Exception {
        mockMvc.perform(post("/api/admin/words")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"english\":\"book\",\"turkish\":\"kitap\"}"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(post("/api/admin/words")
                        .header(AdminAuthInterceptor.ADMIN_HEADER, "wrong")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"english\":\"book\",\"turkish\":\"kitap\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void adminCanCreateUpdateAndDeleteWord() throws Exception {
        String futureDate = LocalDate.now().plusDays(10).toString();

        String response = mockMvc.perform(post("/api/admin/words")
                        .header(AdminAuthInterceptor.ADMIN_HEADER, "testpass")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"english\":\"pencil\",\"turkish\":\"kalem\",\"emoji\":\"✏️\",\"studyDate\":\"" + futureDate + "\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.english", is("pencil")))
                .andExpect(jsonPath("$.turkish", is("kalem")))
                .andReturn()
                .getResponse()
                .getContentAsString();

        Long id = wordRepository.findByStudyDateOrderByIdAsc(LocalDate.parse(futureDate)).get(0).getId();

        mockMvc.perform(put("/api/admin/words/" + id)
                        .header(AdminAuthInterceptor.ADMIN_HEADER, "testpass")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"english\":\"pen\",\"turkish\":\"tükenmez kalem\",\"emoji\":\"🖊️\",\"studyDate\":\"" + futureDate + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.english", is("pen")));

        mockMvc.perform(delete("/api/admin/words/" + id)
                        .header(AdminAuthInterceptor.ADMIN_HEADER, "testpass"))
                .andExpect(status().isNoContent());
    }

    @Test
    void adminCanBulkAddWithAutoSplitTenPerDay() throws Exception {
        String startDate = LocalDate.now().plusDays(30).toString();
        StringBuilder lines = new StringBuilder();
        for (int i = 1; i <= 12; i++) {
            lines.append("word").append(i).append(" = kelime").append(i).append("\\n");
        }

        mockMvc.perform(post("/api/admin/words/bulk")
                        .header(AdminAuthInterceptor.ADMIN_HEADER, "testpass")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"text\":\"" + lines + "\",\"startDate\":\"" + startDate + "\",\"autoSplitByDay\":true}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.addedCount", is(12)));

        LocalDate d1 = LocalDate.parse(startDate);
        LocalDate d2 = d1.plusDays(1);
        mockMvc.perform(get("/api/words/date/" + d1))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(10)));
        mockMvc.perform(get("/api/words/date/" + d2))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)));
    }

    @Test
    void publicReadEndpointsAreCachedAndEvictedOnAdminWrite() throws Exception {
        LocalDate today = LocalDate.now();

        mockMvc.perform(get("/api/words/today")).andExpect(status().isOk());
        mockMvc.perform(get("/api/words/dates")).andExpect(status().isOk());
        mockMvc.perform(get("/api/words/review")).andExpect(status().isOk());

        assertNotNull(cacheManager.getCache(CacheConfig.WORDS_BY_DATE).get(today));
        assertNotNull(cacheManager.getCache(CacheConfig.AVAILABLE_DATES).get(today));
        assertNotNull(cacheManager.getCache(CacheConfig.REVIEW_POOL).get(today));

        // Admin mutation should evict all public caches
        String newDate = today.plusDays(40).toString();
        mockMvc.perform(post("/api/admin/words")
                        .header(AdminAuthInterceptor.ADMIN_HEADER, "testpass")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"english\":\"cloud\",\"turkish\":\"bulut\",\"emoji\":\"☁️\",\"studyDate\":\"" + newDate + "\"}"))
                .andExpect(status().isCreated());

        assertNull(cacheManager.getCache(CacheConfig.WORDS_BY_DATE).get(today));
        assertNull(cacheManager.getCache(CacheConfig.AVAILABLE_DATES).get(today));
        assertNull(cacheManager.getCache(CacheConfig.REVIEW_POOL).get(today));
    }
}
