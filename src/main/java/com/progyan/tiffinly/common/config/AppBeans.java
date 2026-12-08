package com.progyan.tiffinly.common.config;

import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Feature-agnostic collaborators. Features take the {@link Clock} by injection so
 * time is controllable in tests instead of read from {@code Instant.now()}.
 */
@Configuration(proxyBeanMethods = false)
class AppBeans {

    @Bean
    Clock clock() {
        return Clock.systemDefaultZone();
    }
}
