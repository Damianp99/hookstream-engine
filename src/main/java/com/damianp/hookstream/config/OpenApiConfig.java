package com.damianp.hookstream.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.info.License;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class OpenApiConfig {

    @Bean
    OpenAPI hookstreamOpenApi() {
        return new OpenAPI()
                .info(new Info()
                        .title("HookStream Engine API")
                        .description("Webhook and event delivery engine with HMAC-SHA256 signing, exponential backoff retries, dead-letter queue, and replay.")
                        .version("1.0.0")
                        .license(new License().name("MIT").url("https://opensource.org/licenses/MIT")));
    }
}
