package io.github.vojtechjanku.overpowered;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * A real Postgres in Docker for integration tests, the same version as compose.yaml.
 * {@code @ServiceConnection} points the app's datasource at it; no URLs or passwords needed.
 * Spring caches the test context, so all test classes that import this share one container.
 */
@TestConfiguration(proxyBeanMethods = false)
public class TestcontainersConfiguration {

    @Bean
    @ServiceConnection
    PostgreSQLContainer postgres() {
        return new PostgreSQLContainer("postgres:18-alpine");
    }

    @Bean
    TestMailbox mailbox() {
        return new TestMailbox();
    }
}
