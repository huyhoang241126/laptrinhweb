package com.example.cafe.user.controller;

import com.cafe.common.security.Authenticated;
import com.cafe.common.web.AuthContext;
import com.example.cafe.user.dto.Dtos.*;
import com.example.cafe.user.service.AuthService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/auth")
public class AuthController {
    private final AuthService auth;

    public AuthController(AuthService auth) {
        this.auth = auth;
    }

    @PostMapping("/register")
    public ResponseEntity<AuthResponse> register(@Valid @RequestBody RegisterRequest req) {
        return ResponseEntity.status(HttpStatus.CREATED).body(auth.register(req));
    }

    @PostMapping("/login")
    public AuthResponse login(@Valid @RequestBody LoginRequest req) {
        return auth.login(req);
    }

    @PostMapping("/guest")
    public AuthResponse guest(@Valid @RequestBody GuestRequest req) {
        return auth.guest(req.tableToken());
    }

    @PostMapping("/refresh")
    public AuthTokens refresh(@Valid @RequestBody RefreshRequest req) {
        return auth.refresh(req.refreshToken());
    }

    @Authenticated
    @PostMapping("/logout")
    public ResponseEntity<Void> logout(AuthContext user,
                                       @RequestHeader(value = "Authorization", required = false) String bearer,
                                       @RequestBody(required = false) LogoutRequest req) {
        auth.logout(bearer, req == null ? null : req.refreshToken());
        return ResponseEntity.noContent().build();
    }
}
