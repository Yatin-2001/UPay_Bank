package com.example.apiGateway.controller;

import com.example.apiGateway.feign.UserServiceClient;
import com.example.apiGateway.jwt.JwtUtil;
import com.example.apiGateway.model.AuthRequest;
import com.example.apiGateway.model.AuthResponse;
import com.example.apiGateway.model.RegisterRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/auth")
@RequiredArgsConstructor
public class AuthController {

    private final UserServiceClient userClient;
    private final JwtUtil jwtUtil;

    @PostMapping("/register")
    public ResponseEntity<?> register(@RequestBody RegisterRequest req) {
        userClient.register(req);
        return ResponseEntity.ok().build();
    }

    @PostMapping("/login")
    public ResponseEntity<AuthResponse> login(@RequestBody AuthRequest req) {
        boolean ok = userClient.validate(req);
        if (!ok) {
            return ResponseEntity.status(401).build();
        }
        // fetch userId for inclusion in JWT
        String userId = userClient.getUserId(req.getUsername());
        String token = jwtUtil.generateToken(userId, req.getUsername());
        return ResponseEntity.ok(new AuthResponse(token, "Bearer"));
    }
}
