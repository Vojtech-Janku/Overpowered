package io.github.vojtechjanku.overpowered;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

/**
 * A clock a test can move: {@code Clock.fixed} can't change, and the clock tests need "before
 * midnight" and "after midnight" in one test. Always in UTC; {@code withZone} returns a fixed
 * snapshot, which is fine because the app only uses it for one {@code LocalDate.now(...)}.
 */
public class MutableClock extends Clock {

    private volatile Instant now;

    public MutableClock(Instant now) {
        this.now = now;
    }

    public void set(Instant now) {
        this.now = now;
    }

    @Override
    public Instant instant() {
        return now;
    }

    @Override
    public ZoneId getZone() {
        return ZoneOffset.UTC;
    }

    @Override
    public Clock withZone(ZoneId zone) {
        return Clock.fixed(now, zone);
    }

    /**
     * Replaces the app's clock. {@code @Primary} makes it win over {@code TimeConfig.clock()};
     * the method has another name, because Boot refuses to override a bean of the same name.
     */
    @TestConfiguration(proxyBeanMethods = false)
    public static class Config {

        @Bean
        @Primary
        MutableClock mutableClock() {
            return new MutableClock(Instant.parse("2026-11-23T12:00:00Z"));
        }
    }
}
