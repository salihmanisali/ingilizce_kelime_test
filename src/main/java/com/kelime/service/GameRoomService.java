package com.kelime.service;

import com.kelime.dto.WordDto;
import com.kelime.model.WordPack;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class GameRoomService {

    public static final long QR_TTL_SECONDS = 60;
    private static final long ROOM_MAX_IDLE_SECONDS = 3600;

    private final WordService wordService;
    private final SecureRandom secureRandom = new SecureRandom();
    private final Map<String, GameRoom> rooms = new ConcurrentHashMap<>();
    private final Map<String, String> joinTokenToRoomId = new ConcurrentHashMap<>();

    public GameRoomService(WordService wordService) {
        this.wordService = wordService;
    }

    public CreateRoomResult createRoom(Long packId, String direction) {
        cleanupExpiredRooms();

        WordPack pack = wordService.getPackOrThrow(packId);
        List<WordDto> words = wordService.getWordsByPack(packId);
        if (words.isEmpty()) {
            throw new IllegalArgumentException("Bu pakette henüz kelime yok.");
        }

        String safeDir = "tr-en".equals(direction) ? "tr-en" : "en-tr";
        String roomId = randomToken(8);
        String hostToken = randomToken(16);
        String joinToken = randomToken(16);
        Instant expiresAt = Instant.now().plusSeconds(QR_TTL_SECONDS);

        GameRoom room = new GameRoom(roomId, pack.getId(), pack.getName(), pack.getEmoji(), safeDir, words, hostToken, joinToken, expiresAt);
        rooms.put(roomId, room);
        joinTokenToRoomId.put(joinToken, roomId);

        return new CreateRoomResult(roomId, hostToken, joinToken, expiresAt.toEpochMilli(), QR_TTL_SECONDS, pack.getName(), safeDir);
    }

    public RefreshQrResult refreshQr(String roomId, String hostToken) {
        GameRoom room = getRoomOrThrow(roomId);
        synchronized (room) {
            if (!room.hostToken.equals(hostToken)) {
                throw new IllegalArgumentException("Yetkisiz işlem.");
            }
            if (room.status != RoomStatus.WAITING) {
                throw new IllegalArgumentException("Oyun zaten başlamış.");
            }
            if (room.joinToken != null) {
                joinTokenToRoomId.remove(room.joinToken);
            }
            String newJoinToken = randomToken(16);
            Instant expiresAt = Instant.now().plusSeconds(QR_TTL_SECONDS);
            room.joinToken = newJoinToken;
            room.joinExpiresAt = expiresAt;
            room.lastActivity = Instant.now();
            joinTokenToRoomId.put(newJoinToken, roomId);
            return new RefreshQrResult(newJoinToken, expiresAt.toEpochMilli(), QR_TTL_SECONDS);
        }
    }

    public String getActiveJoinToken(String roomId, String hostToken) {
        GameRoom room = getRoomOrThrow(roomId);
        synchronized (room) {
            if (!room.hostToken.equals(hostToken)) {
                throw new IllegalArgumentException("Yetkisiz işlem.");
            }
            if (room.status != RoomStatus.WAITING || room.joinToken == null) {
                throw new IllegalArgumentException("QR kodu artık geçerli değil.");
            }
            return room.joinToken;
        }
    }

    public JoinRoomResult joinRoom(String joinToken) {
        if (joinToken == null || joinToken.isBlank()) {
            throw new IllegalArgumentException("Geçersiz QR kodu.");
        }
        String roomId = joinTokenToRoomId.remove(joinToken.trim());
        if (roomId == null) {
            throw new IllegalArgumentException("QR kodunun süresi dolmuş veya daha önce kullanılmış.");
        }
        GameRoom room = rooms.get(roomId);
        if (room == null) {
            throw new IllegalArgumentException("Oda bulunamadı.");
        }

        synchronized (room) {
            if (room.status != RoomStatus.WAITING || !joinToken.equals(room.joinToken)) {
                throw new IllegalArgumentException("QR kodu artık geçerli değil.");
            }
            if (Instant.now().isAfter(room.joinExpiresAt)) {
                room.joinToken = null;
                throw new IllegalArgumentException("QR kodunun süresi doldu. Yeni QR okutun.");
            }

            // Single-use: invalidate immediately
            room.joinToken = null;
            room.guestToken = randomToken(16);
            room.status = RoomStatus.PLAYING;
            room.lastActivity = Instant.now();

            broadcastState(room);
            return new JoinRoomResult(room.roomId, room.guestToken, buildView(room, room.guestToken));
        }
    }

    public RoomView getState(String roomId, String token) {
        GameRoom room = getRoomOrThrow(roomId);
        synchronized (room) {
            verifyMember(room, token);
            room.lastActivity = Instant.now();
            return buildView(room, token);
        }
    }

    public SseEmitter subscribe(String roomId, String token) {
        GameRoom room = getRoomOrThrow(roomId);
        synchronized (room) {
            verifyMember(room, token);
            SseEmitter emitter = new SseEmitter(30 * 60 * 1000L);
            boolean isHost = room.hostToken.equals(token);
            if (isHost) {
                closeQuietly(room.hostEmitter);
                room.hostEmitter = emitter;
            } else {
                closeQuietly(room.guestEmitter);
                room.guestEmitter = emitter;
            }

            emitter.onCompletion(() -> clearEmitter(room, isHost, emitter));
            emitter.onTimeout(() -> clearEmitter(room, isHost, emitter));
            emitter.onError(e -> clearEmitter(room, isHost, emitter));

            sendSnapshot(emitter, buildView(room, token));
            return emitter;
        }
    }

    public RoomView judge(String roomId, String token, String action) {
        GameRoom room = getRoomOrThrow(roomId);
        synchronized (room) {
            verifyMember(room, token);
            if (!isAsker(room, token)) {
                throw new IllegalArgumentException("Sadece soran kişi değerlendirme yapabilir.");
            }
            if (room.status != RoomStatus.PLAYING || room.queue.isEmpty()) {
                return buildView(room, token);
            }

            WordDto current = room.queue.removeFirst();
            if ("RETRY".equalsIgnoreCase(action)) {
                room.queue.addLast(current);
                room.retryCount++;
                room.lastFeedback = "RETRY";
            } else {
                room.learnedCount++;
                room.lastFeedback = "KNOWN";
                if (room.queue.isEmpty()) {
                    room.status = RoomStatus.FINISHED;
                }
            }
            room.lastActivity = Instant.now();
            broadcastState(room);
            return buildView(room, token);
        }
    }

    public RoomView restart(String roomId, String token, boolean swapRoles) {
        GameRoom room = getRoomOrThrow(roomId);
        synchronized (room) {
            verifyMember(room, token);
            if (room.guestToken == null) {
                throw new IllegalArgumentException("Diğer oyuncu henüz katılmadı.");
            }
            if (swapRoles) {
                room.hostIsAsker = !room.hostIsAsker;
            }
            room.queue.clear();
            room.queue.addAll(room.originalWords);
            room.learnedCount = 0;
            room.retryCount = 0;
            room.lastFeedback = null;
            room.status = RoomStatus.PLAYING;
            room.lastActivity = Instant.now();
            broadcastState(room);
            return buildView(room, token);
        }
    }

    public void leave(String roomId, String token) {
        GameRoom room = rooms.get(roomId);
        if (room == null) return;
        synchronized (room) {
            if (!room.hostToken.equals(token) && !Objects.equals(room.guestToken, token)) {
                return;
            }
            room.status = RoomStatus.CLOSED;
            if (room.joinToken != null) {
                joinTokenToRoomId.remove(room.joinToken);
                room.joinToken = null;
            }
            broadcastState(room);
            closeQuietly(room.hostEmitter);
            closeQuietly(room.guestEmitter);
            rooms.remove(roomId);
        }
    }

    private boolean isAsker(GameRoom room, String token) {
        boolean isHost = room.hostToken.equals(token);
        return isHost == room.hostIsAsker;
    }

    private void verifyMember(GameRoom room, String token) {
        if (token == null || (!room.hostToken.equals(token) && !Objects.equals(room.guestToken, token))) {
            throw new IllegalArgumentException("Bu odaya erişim yetkiniz yok.");
        }
    }

    private GameRoom getRoomOrThrow(String roomId) {
        GameRoom room = rooms.get(roomId);
        if (room == null) {
            throw new NoSuchElementException("Oda bulunamadı veya kapatıldı.");
        }
        return room;
    }

    private void broadcastState(GameRoom room) {
        if (room.hostEmitter != null) {
            sendSnapshot(room.hostEmitter, buildView(room, room.hostToken));
        }
        if (room.guestEmitter != null && room.guestToken != null) {
            sendSnapshot(room.guestEmitter, buildView(room, room.guestToken));
        }
    }

    private void sendSnapshot(SseEmitter emitter, RoomView view) {
        try {
            emitter.send(SseEmitter.event().name("state").data(view));
        } catch (IOException | IllegalStateException ignored) {
            closeQuietly(emitter);
        }
    }

    private RoomView buildView(GameRoom room, String token) {
        boolean asker = isAsker(room, token);
        CurrentCardView card = null;
        if (room.status == RoomStatus.PLAYING && !room.queue.isEmpty()) {
            WordDto w = room.queue.peekFirst();
            boolean enToTr = "en-tr".equals(room.direction);
            String prompt = enToTr ? w.english() : w.turkish();
            String promptLang = enToTr ? "en-US" : "tr-TR";
            String promptLabel = enToTr ? "İNGİLİZCE" : "TÜRKÇE";

            if (asker) {
                String answer = enToTr ? w.turkish() : w.english();
                String answerLang = enToTr ? "tr-TR" : "en-US";
                String answerLabel = enToTr ? "TÜRKÇE" : "İNGİLİZCE";
                card = new CurrentCardView(
                        prompt, promptLang, promptLabel,
                        answer, answerLang, answerLabel,
                        w.emoji()
                );
            } else {
                // Guesser NEVER receives the answer
                card = new CurrentCardView(
                        prompt, promptLang, promptLabel,
                        null, null, null,
                        w.emoji()
                );
            }
        }

        return new RoomView(
                room.roomId,
                room.status.name(),
                asker,
                room.packId,
                room.packName,
                room.packEmoji,
                room.direction,
                room.originalWords.size(),
                room.learnedCount,
                room.retryCount,
                room.lastFeedback,
                card
        );
    }

    private void clearEmitter(GameRoom room, boolean isHost, SseEmitter emitter) {
        synchronized (room) {
            if (isHost && room.hostEmitter == emitter) {
                room.hostEmitter = null;
            } else if (!isHost && room.guestEmitter == emitter) {
                room.guestEmitter = null;
            }
        }
    }

    private void closeQuietly(SseEmitter emitter) {
        if (emitter != null) {
            try {
                emitter.complete();
            } catch (Exception ignored) {
            }
        }
    }

    private void cleanupExpiredRooms() {
        Instant cutoff = Instant.now().minusSeconds(ROOM_MAX_IDLE_SECONDS);
        rooms.entrySet().removeIf(entry -> {
            GameRoom r = entry.getValue();
            if (r.lastActivity.isBefore(cutoff)) {
                if (r.joinToken != null) {
                    joinTokenToRoomId.remove(r.joinToken);
                }
                closeQuietly(r.hostEmitter);
                closeQuietly(r.guestEmitter);
                return true;
            }
            return false;
        });
    }

    private String randomToken(int byteLen) {
        byte[] buf = new byte[byteLen];
        secureRandom.nextBytes(buf);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(buf);
    }

    public enum RoomStatus {
        WAITING, PLAYING, FINISHED, CLOSED
    }

    private static class GameRoom {
        final String roomId;
        final Long packId;
        final String packName;
        final String packEmoji;
        final String direction;
        final List<WordDto> originalWords;
        final Deque<WordDto> queue = new ArrayDeque<>();
        final String hostToken;

        String guestToken;
        String joinToken;
        Instant joinExpiresAt;
        RoomStatus status = RoomStatus.WAITING;
        boolean hostIsAsker = true;
        int learnedCount = 0;
        int retryCount = 0;
        String lastFeedback;
        Instant lastActivity = Instant.now();

        SseEmitter hostEmitter;
        SseEmitter guestEmitter;

        GameRoom(String roomId, Long packId, String packName, String packEmoji, String direction,
                 List<WordDto> words, String hostToken, String joinToken, Instant joinExpiresAt) {
            this.roomId = roomId;
            this.packId = packId;
            this.packName = packName;
            this.packEmoji = packEmoji;
            this.direction = direction;
            this.originalWords = List.copyOf(words);
            this.queue.addAll(words);
            this.hostToken = hostToken;
            this.joinToken = joinToken;
            this.joinExpiresAt = joinExpiresAt;
        }
    }

    public record CreateRoomResult(
            String roomId,
            String hostToken,
            String joinToken,
            long joinExpiresAt,
            long ttlSeconds,
            String packName,
            String direction
    ) {}

    public record RefreshQrResult(
            String joinToken,
            long joinExpiresAt,
            long ttlSeconds
    ) {}

    public record JoinRoomResult(
            String roomId,
            String token,
            RoomView state
    ) {}

    public record CurrentCardView(
            String prompt,
            String promptLang,
            String promptLabel,
            String answer,
            String answerLang,
            String answerLabel,
            String emoji
    ) {}

    public record RoomView(
            String roomId,
            String status,
            boolean asker,
            Long packId,
            String packName,
            String packEmoji,
            String direction,
            int totalWords,
            int learnedCount,
            int retryCount,
            String lastFeedback,
            CurrentCardView currentCard
    ) {}
}
