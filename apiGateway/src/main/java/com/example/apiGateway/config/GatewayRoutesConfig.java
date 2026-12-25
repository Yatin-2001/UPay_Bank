package com.example.apiGateway.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.gateway.route.RouteLocator;
import org.springframework.cloud.gateway.route.builder.RouteLocatorBuilder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class GatewayRoutesConfig {

    @Value("${services.user.base-url}")
    private String userServiceUrl;

    @Value("${services.account.base-url}")
    private String accountServiceUrl;

    @Value("${services.ledger.base-url}")
    private String ledgerServiceUrl;

    @Bean
    public RouteLocator customRoutes(RouteLocatorBuilder builder) {
        return builder.routes()
                .route("user-service", r -> r.path("/api/users/**").uri(userServiceUrl))
                .route("account-service", r -> r.path("/api/accounts/**").uri(accountServiceUrl))
                .route("ledger-service", r -> r.path("/api/ledger/**").uri(ledgerServiceUrl))
                .build();
    }
}