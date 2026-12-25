package com.example.apiGateway.controller;

import com.example.apiGateway.jwt.JwtUtil;
import com.example.apiGateway.model.AuthRequest;
import com.example.apiGateway.model.AuthResponse;
import com.example.apiGateway.model.RegisterRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.reactive.function.client.WebClientResponseException;
import reactor.core.publisher.Mono;

import java.util.Map;

@RestController
@RequestMapping("/auth")
@RequiredArgsConstructor
public class AuthController {

    private final WebClient userServiceWebClient;
    private final JwtUtil jwtUtil;

    @PostMapping("/register")
    public Mono<ResponseEntity<Object>> register(@RequestBody RegisterRequest req) {
        return userServiceWebClient.post()
                .uri("/internal/users/register")
                .bodyValue(req)
                .retrieve()
                .toBodilessEntity()
                .map(res -> ResponseEntity.status(HttpStatus.CREATED).<Object>body(Map.of("message", "User registered")))
                .onErrorResume(WebClientResponseException.class, ex ->
                        Mono.just(ResponseEntity.status(ex.getStatusCode()).body(ex.getResponseBodyAsString())));
    }

    @PostMapping("/login")
    public Mono<ResponseEntity<AuthResponse>> login(@RequestBody AuthRequest req) {
        return userServiceWebClient.post()
                .uri("/internal/users/validate")
                .bodyValue(req)
                .retrieve()
                .bodyToMono(Boolean.class)
                .flatMap(valid -> {
                    if (!Boolean.TRUE.equals(valid)) {
                        return Mono.just(ResponseEntity.status(HttpStatus.UNAUTHORIZED).<AuthResponse>build());
                    }
                    return userServiceWebClient.get()
                            .uri("/internal/users/id-by-username/{username}", req.getUsername())
                            .retrieve()
                            .bodyToMono(String.class)
                            .map(userId -> {
                                String token = jwtUtil.generateToken(userId, req.getUsername());
                                return ResponseEntity.ok(new AuthResponse(token, "Bearer"));
                            });
                });
    }
}