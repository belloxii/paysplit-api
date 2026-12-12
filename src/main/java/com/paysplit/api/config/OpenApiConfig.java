package com.paysplit.api.config;

import io.swagger.v3.oas.annotations.OpenAPIDefinition;
import io.swagger.v3.oas.annotations.enums.SecuritySchemeType;
import io.swagger.v3.oas.annotations.info.Info;
import io.swagger.v3.oas.annotations.security.SecurityScheme;
import org.springframework.context.annotation.Configuration;

@Configuration
@OpenAPIDefinition(info = @Info(
        title = "PaySplit API",
        version = "1.0",
        description = "REST API for PaySplit accounts, identity verification, salary collection, allocation rules, wallets and payment operations. Authenticated endpoints use a JWT bearer token. Provider webhooks are authenticated with their provider signatures."))
@SecurityScheme(name = "bearerAuth", type = SecuritySchemeType.HTTP,
        scheme = "bearer", bearerFormat = "JWT",
        description = "Paste the PaySplit access token without the Bearer prefix.")
public class OpenApiConfig {}
