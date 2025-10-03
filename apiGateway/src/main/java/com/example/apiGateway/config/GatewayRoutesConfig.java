package com.example.apiGateway.config;

import org.springframework.cloud.gateway.route.RouteLocator;
import org.springframework.cloud.gateway.route.builder.RouteLocatorBuilder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class GatewayRoutesConfig {

    @Bean
    public RouteLocator customRoutes(RouteLocatorBuilder builder) {
        return builder.routes()
                .route("user-service", r -> r.path("/api/users/**")
                        .uri("http://localhost:8081"))
                .route("account-service", r -> r.path("/api/accounts/**")
                        .uri("http://localhost:8082"))
                .route("ledger-service", r -> r.path("/api/ledger/**")
                        .uri("http://localhost:8083"))
                .build();
    }
}
