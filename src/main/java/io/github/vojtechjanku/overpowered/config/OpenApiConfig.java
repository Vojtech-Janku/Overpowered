package io.github.vojtechjanku.overpowered.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;

@Configuration(proxyBeanMethods = false)
class OpenApiConfig {

    @Bean
    OpenAPI openApi() {
        return new OpenAPI().info(new Info()
                .title("Overpowered API")
                .version("0.1.0")
                .description("RPG habit tracker: habits, quests, missions, XP, gold and guild raids."));
    }
}
