package com.example.apiGateway.feign;

import com.example.apiGateway.model.AuthRequest;
import com.example.apiGateway.model.RegisterRequest;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.*;

@FeignClient(name = "user-service", url = "${services.user.base-url}")
public interface UserServiceClient {

    @PostMapping("/internal/users/register")
    void register(@RequestBody RegisterRequest request);

    @PostMapping("/internal/users/validate")
    boolean validate(@RequestBody AuthRequest request);

    @GetMapping("/internal/users/id-by-username/{username}")
    String getUserId(@PathVariable("username") String username);
}
