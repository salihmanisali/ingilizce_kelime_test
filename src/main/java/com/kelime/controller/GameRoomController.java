package com.kelime.controller;

import com.kelime.service.GameRoomService;
import com.kelime.service.QrCodeService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.Map;

@RestController
@RequestMapping("/api/rooms")
public class GameRoomController {

    private final GameRoomService gameRoomService;
    private final QrCodeService qrCodeService;

    public GameRoomController(GameRoomService gameRoomService, QrCodeService qrCodeService) {
        this.gameRoomService = gameRoomService;
        this.qrCodeService = qrCodeService;
    }

    @PostMapping
    public GameRoomService.CreateRoomResult createRoom(@RequestBody Map<String, Object> body) {
        if (body.get("packId") == null) {
            throw new IllegalArgumentException("Paket seçilmelidir.");
        }
        Long packId = ((Number) body.get("packId")).longValue();
        String direction = body.get("direction") != null ? body.get("direction").toString() : "en-tr";
        return gameRoomService.createRoom(packId, direction);
    }

    @PostMapping("/{roomId}/refresh-qr")
    public GameRoomService.RefreshQrResult refreshQr(@PathVariable String roomId,
                                                     @RequestBody Map<String, String> body) {
        return gameRoomService.refreshQr(roomId, body.get("token"));
    }

    @GetMapping(value = "/{roomId}/qr.svg", produces = "image/svg+xml")
    public ResponseEntity<String> getQrSvg(@PathVariable String roomId,
                                           @RequestParam String token,
                                           HttpServletRequest request) {
        String joinToken = gameRoomService.getActiveJoinToken(roomId, token);
        String baseUrl = resolveBaseUrl(request);
        String joinUrl = baseUrl + "/?join=" + joinToken;
        String svg = qrCodeService.generateSvg(joinUrl);
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .contentType(MediaType.valueOf("image/svg+xml"))
                .body(svg);
    }

    @PostMapping("/join")
    public GameRoomService.JoinRoomResult joinRoom(@RequestBody Map<String, String> body) {
        return gameRoomService.joinRoom(body.get("joinToken"));
    }

    @GetMapping("/{roomId}/state")
    public GameRoomService.RoomView getState(@PathVariable String roomId, @RequestParam String token) {
        return gameRoomService.getState(roomId, token);
    }

    @GetMapping(value = "/{roomId}/events", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter subscribe(@PathVariable String roomId, @RequestParam String token) {
        return gameRoomService.subscribe(roomId, token);
    }

    @PostMapping("/{roomId}/judge")
    public GameRoomService.RoomView judge(@PathVariable String roomId,
                                          @RequestBody Map<String, String> body) {
        return gameRoomService.judge(roomId, body.get("token"), body.get("action"));
    }

    @PostMapping("/{roomId}/restart")
    public GameRoomService.RoomView restart(@PathVariable String roomId,
                                            @RequestBody Map<String, Object> body) {
        String token = body.get("token") != null ? body.get("token").toString() : null;
        boolean swapRoles = Boolean.TRUE.equals(body.get("swapRoles"));
        return gameRoomService.restart(roomId, token, swapRoles);
    }

    @PostMapping("/{roomId}/leave")
    public Map<String, Object> leave(@PathVariable String roomId,
                                     @RequestBody Map<String, String> body) {
        gameRoomService.leave(roomId, body.get("token"));
        return Map.of("closed", true);
    }

    private String resolveBaseUrl(HttpServletRequest request) {
        String proto = request.getHeader("X-Forwarded-Proto");
        if (proto == null || proto.isBlank()) {
            proto = request.getScheme();
        }
        String host = request.getHeader("X-Forwarded-Host");
        if (host == null || host.isBlank()) {
            host = request.getHeader("Host");
        }
        if (host == null || host.isBlank()) {
            int port = request.getServerPort();
            String portPart = (port == 80 || port == 443) ? "" : ":" + port;
            host = request.getServerName() + portPart;
        }
        return proto + "://" + host;
    }
}
