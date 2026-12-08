package com.progyan.tiffinly.common.config;

import java.nio.file.Path;

/**
 * Resolves the writable application data directory. The database, backups and logs
 * live there, never next to the installed application files.
 */
public final class AppDirectories {

    private AppDirectories() {
    }

    public static Path resolveDataDir(String configured) {
        if (configured != null && !configured.isBlank()) {
            return Path.of(configured).toAbsolutePath().normalize();
        }
        String os = System.getProperty("os.name", "").toLowerCase();
        if (os.contains("win")) {
            String appData = System.getenv("APPDATA");
            Path base = (appData == null || appData.isBlank())
                    ? Path.of(System.getProperty("user.home"), "AppData", "Roaming")
                    : Path.of(appData);
            return base.resolve("Tiffinly");
        }
        String xdg = System.getenv("XDG_DATA_HOME");
        Path base = (xdg == null || xdg.isBlank())
                ? Path.of(System.getProperty("user.home"), ".local", "share")
                : Path.of(xdg);
        return base.resolve("tiffinly");
    }
}
