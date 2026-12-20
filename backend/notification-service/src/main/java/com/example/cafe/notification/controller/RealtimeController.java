package com.example.cafe.notification.controller;

import com.cafe.common.security.Authenticated;
import com.cafe.common.web.AuthContext;
import com.example.cafe.notification.service.SseHub;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@RestController
@RequestMapping("/api/realtime")
public class RealtimeController {
    private final SseHub sseHub;

    public RealtimeController(SseHub sseHub) {
        this.sseHub = sseHub;
    }

    @Authenticated
    @GetMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter stream(AuthContext user, HttpServletResponse response) {
        response.setHeader("X-Accel-Buffering", "no");
        response.setHeader("Cache-Control", "no-cache");
        return sseHub.register(user);
    }
}
