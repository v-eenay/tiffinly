package com.progyan.tiffinly.hardware.audio;

import com.progyan.tiffinly.common.config.AppSettings;
import java.nio.file.Path;
import java.util.Locale;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Picks the speaker for this installation: Windows SAPI on Windows, otherwise a log
 * file in the data directory. Recorded clips can replace this later behind the same
 * gateway.
 */
@Configuration(proxyBeanMethods = false)
class AudioConfig {

    @Bean
    AnnouncementGateway announcementGateway(AppSettings settings) {
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        if (os.contains("win")) {
            return new SapiSpeechGateway();
        }
        Path log = settings.resolvedDataDir().resolve("announcements.log");
        return new FileAnnouncementGateway(log);
    }
}
