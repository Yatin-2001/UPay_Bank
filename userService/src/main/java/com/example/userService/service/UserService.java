package com.example.userService.service;

import com.example.userService.dto.UserDto;
import com.example.userService.entity.User;
import com.example.userService.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Service
@RequiredArgsConstructor
public class UserService {

    private final UserRepository repo;
    private final PasswordEncoder encoder;

    @Transactional
    public void register(String username, String rawPassword, String email, String fullName, String phone) {
        if (repo.existsByUsername(username)) {
            throw new IllegalArgumentException("Username already exists");
        }
        if (repo.existsByEmail(email)) {
            throw new IllegalArgumentException("Email already exists");
        }
        User u = new User();
        u.setId(UUID.randomUUID());
        u.setUsername(username);
        u.setEmail(email);
        u.setFullName(fullName);
        u.setPhone(phone);
        u.setPasswordHash(encoder.encode(rawPassword));
        u.setKycStatus("PENDING");
        repo.save(u);
    }

    @Transactional(readOnly = true)
    public boolean validateLogin(String username, String rawPassword) {
        return repo.findByUsername(username)
                .map(u -> encoder.matches(rawPassword, u.getPasswordHash()))
                .orElse(false);
    }

    @Transactional(readOnly = true)
    public UUID getUserIdByUsername(String username) {
        return repo.findByUsername(username)
                .map(User::getId)
                .orElseThrow(() -> new IllegalArgumentException("User not found"));
    }

    public static UserDto toDto(User u) {
        UserDto dto = new UserDto();
        dto.setId(u.getId());
        dto.setUsername(u.getUsername());
        dto.setEmail(u.getEmail());
        dto.setFullName(u.getFullName());
        dto.setPhone(u.getPhone());
        dto.setKycStatus(u.getKycStatus());
        return dto;
    }
}
