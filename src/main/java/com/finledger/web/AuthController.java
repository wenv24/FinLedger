package com.finledger.web;

import com.finledger.dto.AuthResponse;
import com.finledger.dto.LoginRequest;
import com.finledger.dto.RegisterRequest;
import com.finledger.service.AuthService;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthService authService;
    private final boolean demoLoginEnabled;

    public AuthController(
            AuthService authService,
            @Value("${app.demo-login.enabled:false}") boolean demoLoginEnabled
    ) {
        this.authService = authService;
        this.demoLoginEnabled = demoLoginEnabled;
    }

    @GetMapping("/mode")
    public ResponseEntity<Map<String, Boolean>> loginMode() {
        return ResponseEntity.ok(Map.of("demoLoginEnabled", demoLoginEnabled));
    }

    @PostMapping("/register")
    public ResponseEntity<AuthResponse> register(@Valid @RequestBody RegisterRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(authService.register(request));
    }

    @PostMapping("/login")
    public ResponseEntity<AuthResponse> login(@Valid @RequestBody LoginRequest request) {
        return ResponseEntity.ok(authService.login(request));
    }
}
