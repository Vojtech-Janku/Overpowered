package io.github.vojtechjanku.overpowered.config;

import java.time.Clock;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Every piece of code that needs "now" gets it from this Clock instead of calling Instant.now().
 * Tests replace it with Clock.fixed(...) to check behaviour around a user's local midnight.
 */
@Configuration(proxyBeanMethods = false)
public class TimeConfig {

    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }
}
