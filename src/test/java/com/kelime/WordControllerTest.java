package com.kelime;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.kelime.config.AdminAuthInterceptor;
import com.kelime.config.CacheConfig;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.cache.CacheManager;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:testdb_packs;DB_CLOSE_DELAY=-1",
        "app.admin.password=testpass"
})
class WordControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private CacheManager cacheManager;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void publicEndpointsReturnPacksWithFlexibleWordCounts() throws Exception {
        String packsJson = mockMvc.perform(get("/api/packs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(greaterThanOrEqualTo(5))))
                .andExpect(jsonPath("$[0].name", is("Haftanın Günleri")))
                .andExpect(jsonPath("$[0].wordCount", is(7)))
                .andExpect(jsonPath("$[1].name", is("Aylar")))
                .andExpect(jsonPath("$[1].wordCount", is(12)))
                .andReturn().getResponse().getContentAsString();

        JsonNode packs = objectMapper.readTree(packsJson);
        long daysPackId = packs.get(0).get("id").asLong();
        long monthsPackId = packs.get(1).get("id").asLong();

        mockMvc.perform(get("/api/packs/" + daysPackId + "/words"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(7)));

        mockMvc.perform(get("/api/packs/" + monthsPackId + "/words"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(12)));

        mockMvc.perform(get("/api/words/review").param("limit", "10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(10)));
    }

    @Test
    void adminEndpointRejectsWithoutValidPassword() throws Exception {
        mockMvc.perform(post("/api/admin/cache/evict"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(post("/api/admin/packs")
                        .header(AdminAuthInterceptor.ADMIN_HEADER, "wrong")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Test Paketi\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void adminCanManagePacksBulkAddWordsAndEvictCache() throws Exception {
        // Populate caches
        mockMvc.perform(get("/api/packs")).andExpect(status().isOk());
        assertNotNull(cacheManager.getCache(CacheConfig.PACKS).get("all"));

        // Manual cache evict endpoint
        mockMvc.perform(post("/api/admin/cache/evict")
                        .header(AdminAuthInterceptor.ADMIN_HEADER, "testpass"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.cleared", hasItem(CacheConfig.PACKS)));
        assertNull(cacheManager.getCache(CacheConfig.PACKS).get("all"));

        // Create new pack
        String createdPackJson = mockMvc.perform(post("/api/admin/packs")
                        .header(AdminAuthInterceptor.ADMIN_HEADER, "testpass")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Fiiller Test\",\"emoji\":\"🏃\",\"displayOrder\":99}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name", is("Fiiller Test")))
                .andReturn().getResponse().getContentAsString();

        long packId = objectMapper.readTree(createdPackJson).get("id").asLong();

        // Bulk add 4 words to that pack
        mockMvc.perform(post("/api/admin/words/bulk")
                        .header(AdminAuthInterceptor.ADMIN_HEADER, "testpass")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"packId\":" + packId + ",\"text\":\"run = koşmak = 🏃\\njump = zıplamak = 🦘\\nread = okumak = 📖\\nwrite = yazmak = ✍️\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.addedCount", is(4)));

        mockMvc.perform(get("/api/packs/" + packId + "/words"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(4)));

        // Cleanup pack
        mockMvc.perform(delete("/api/admin/packs/" + packId)
                        .header(AdminAuthInterceptor.ADMIN_HEADER, "testpass"))
                .andExpect(status().isNoContent());
    }

    @Test
    void twoPlayerQrRoomSeparatesAskerAndGuesserRolesAndSingleUseQr() throws Exception {
        String packsJson = mockMvc.perform(get("/api/packs")).andReturn().getResponse().getContentAsString();
        long packId = objectMapper.readTree(packsJson).get(0).get("id").asLong();

        // 1. Host creates room
        String roomJson = mockMvc.perform(post("/api/rooms")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"packId\":" + packId + ",\"direction\":\"en-tr\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.roomId", notNullValue()))
                .andExpect(jsonPath("$.joinToken", notNullValue()))
                .andReturn().getResponse().getContentAsString();

        JsonNode roomNode = objectMapper.readTree(roomJson);
        String roomId = roomNode.get("roomId").asText();
        String hostToken = roomNode.get("hostToken").asText();
        String joinToken = roomNode.get("joinToken").asText();

        // 2. Host can fetch SVG QR code
        mockMvc.perform(get("/api/rooms/" + roomId + "/qr.svg").param("token", hostToken))
                .andExpect(status().isOk())
                .andExpect(content().contentType("image/svg+xml"))
                .andExpect(content().string(containsString("<svg")));

        // 3. Guest scans QR and joins
        String joinJson = mockMvc.perform(post("/api/rooms/join")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"joinToken\":\"" + joinToken + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.state.status", is("PLAYING")))
                .andExpect(jsonPath("$.state.asker", is(false)))
                .andExpect(jsonPath("$.state.currentCard.prompt", notNullValue()))
                // Guesser MUST NOT receive the answer!
                .andExpect(jsonPath("$.state.currentCard.answer", nullValue()))
                .andReturn().getResponse().getContentAsString();

        String guestToken = objectMapper.readTree(joinJson).get("token").asText();

        // 4. Same QR token cannot be reused (single-use)
        mockMvc.perform(post("/api/rooms/join")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"joinToken\":\"" + joinToken + "\"}"))
                .andExpect(status().isBadRequest());

        // 5. Host (Asker) sees BOTH prompt and answer
        mockMvc.perform(get("/api/rooms/" + roomId + "/state").param("token", hostToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.asker", is(true)))
                .andExpect(jsonPath("$.currentCard.prompt", notNullValue()))
                .andExpect(jsonPath("$.currentCard.answer", notNullValue()));

        // 6. Guesser cannot judge
        mockMvc.perform(post("/api/rooms/" + roomId + "/judge")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"token\":\"" + guestToken + "\",\"action\":\"KNOWN\"}"))
                .andExpect(status().isBadRequest());

        // 7. Asker judges KNOWN -> advances learnedCount to 1
        mockMvc.perform(post("/api/rooms/" + roomId + "/judge")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"token\":\"" + hostToken + "\",\"action\":\"KNOWN\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.learnedCount", is(1)));

        // 8. Swap roles & restart -> guest becomes Asker, host becomes Guesser!
        mockMvc.perform(post("/api/rooms/" + roomId + "/restart")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"token\":\"" + hostToken + "\",\"swapRoles\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.asker", is(false)))
                .andExpect(jsonPath("$.currentCard.answer", nullValue()));

        mockMvc.perform(get("/api/rooms/" + roomId + "/state").param("token", guestToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.asker", is(true)))
                .andExpect(jsonPath("$.currentCard.answer", notNullValue()));
    }
}
