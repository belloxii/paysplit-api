package com.paysplit.api.config;

import io.swagger.v3.oas.annotations.OpenAPIDefinition;
import io.swagger.v3.oas.annotations.enums.SecuritySchemeType;
import io.swagger.v3.oas.annotations.info.Info;
import io.swagger.v3.oas.annotations.security.SecurityScheme;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import org.springdoc.core.customizers.OperationCustomizer;
import java.util.Set;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Bean;

@Configuration
@OpenAPIDefinition(info = @Info(
        title = "PaySplit API",
        version = "1.0",
        description = "REST API for PaySplit accounts, identity verification, salary collection, allocation rules, wallets and payment operations. Authenticated endpoints use a JWT bearer token. Provider webhooks are authenticated with their provider signatures."))
@SecurityScheme(name = "bearerAuth", type = SecuritySchemeType.HTTP,
        scheme = "bearer", bearerFormat = "JWT",
        description = "Paste the PaySplit access token without the Bearer prefix.")
public class OpenApiConfig {
    @Bean
    OperationCustomizer bearerSecurityForProtectedOperations() {
        Set<String> publicControllers = Set.of("AuthController", "HealthController");
        return (operation, handlerMethod) -> {
            String controller = handlerMethod.getBeanType().getSimpleName();
            if (!publicControllers.contains(controller) && !controller.contains("Webhook")) {
                operation.addSecurityItem(new SecurityRequirement().addList("bearerAuth"));
            }
            return operation;
        };
    }
}
