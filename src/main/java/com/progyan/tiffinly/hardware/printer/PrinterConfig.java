package com.progyan.tiffinly.hardware.printer;

import com.progyan.tiffinly.common.config.AppSettings;
import java.nio.file.Path;
import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Picks the printer for this installation. Until the real device and its connection
 * are chosen, the file printer writes to {@code spool} in the data directory.
 */
@Configuration(proxyBeanMethods = false)
class PrinterConfig {

    @Bean
    PrinterGateway printerGateway(AppSettings settings, Clock clock) {
        Path spool = settings.resolvedDataDir().resolve("spool");
        return new FilePrinterGateway(spool, clock);
    }
}
