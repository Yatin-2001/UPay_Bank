package com.example.userService.controller;

import com.example.userService.dto.UserDto;
import com.example.userService.entity.User;
import com.example.userService.repository.UserRepository;
import com.example.userService.service.UserService;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequiredArgsConstructor
public class UserController {

    private final UserService userService;
    private final UserRepository repo;

    // --- Internal endpoints called by apiGateway AuthController ---
    @PostMapping("/internal/users/register")
    public ResponseEntity<Void> register(@RequestBody RegisterReq req) {
        userService.register(req.getUsername(), req.getPassword(), req.getEmail(), req.getFullName(), req.getPhone());
        return ResponseEntity.status(HttpStatus.CREATED).build();
    }

    @PostMapping("/internal/users/validate")
    public ResponseEntity<Boolean> validate(@RequestBody AuthReq req) {
        boolean ok = userService.validateLogin(req.getUsername(), req.getPassword());
        return ResponseEntity.ok(ok);
    }

    @GetMapping("/internal/users/id-by-username/{username}")
    public ResponseEntity<String> idByUsername(@PathVariable String username) {
        UUID id = userService.getUserIdByUsername(username);
        return ResponseEntity.ok(id.toString());
    }

    // --- External endpoint routed via apiGateway (/api/users/**) ---
    @GetMapping("/api/users/me")
    public ResponseEntity<UserDto> me(@RequestHeader("X-User-Id") String userId) {
        User u = repo.findById(UUID.fromString(userId))
                .orElseThrow(() -> new IllegalArgumentException("User not found"));
        return ResponseEntity.ok(UserService.toDto(u));
    }

    @Data
    public static class RegisterReq {
        private String username;
        private String password;
        private String email;
        private String fullName;
        private String phone;
    }

    @Data
    public static class AuthReq {
        private String username;
        private String password;
    }
}