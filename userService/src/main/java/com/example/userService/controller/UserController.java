package com.example.userService.controller;

import com.example.userService.dto.UserDto;
import com.example.userService.entity.User;
import com.example.userService.repository.UserRepository;
import com.example.userService.service.UserService;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/internal/users")
@RequiredArgsConstructor
public class UserController {

    private final UserService userService;
    private final UserRepository repo;

    @PostMapping("/register")
    public ResponseEntity<?> register(@RequestBody RegisterReq req) {
        userService.register(req.getUsername(), req.getPassword(), req.getEmail(), req.getFullName(), req.getPhone());
        return ResponseEntity.ok().build();
    }

    @PostMapping("/validate")
    public ResponseEntity<Boolean> validate(@RequestBody AuthReq req) {
        boolean ok = userService.validateLogin(req.getUsername(), req.getPassword());
        return ResponseEntity.ok(ok);
    }

    @GetMapping("/id-by-username/{username}")
    public ResponseEntity<String> idByUsername(@PathVariable String username) {
        UUID id = userService.getUserIdByUsername(username);
        return ResponseEntity.ok(id.toString());
    }

    // Optional: a safe external endpoint to fetch current user details using X-User-Id (when called via Gateway)
    @GetMapping("/me")
    public ResponseEntity<UserDto> me(@RequestHeader(value = "X-User-Id") String userId) {
        User u = repo.findById(UUID.fromString(userId))
                .orElseThrow(() -> new IllegalArgumentException("User not found"));
        return ResponseEntity.ok(UserService.toDto(u));
    }

    // ---- Request DTOs for this controller ----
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
