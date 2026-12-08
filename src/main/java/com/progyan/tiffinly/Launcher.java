package com.progyan.tiffinly;

/**
 * Process entry point.
 *
 * <p>The JVM's launcher refuses to start a main class that extends
 * {@link javafx.application.Application} unless JavaFX is on the module path
 * ("JavaFX runtime components are missing"). This build puts JavaFX on the
 * classpath, so {@code main} lives here instead and delegates to
 * {@link TiffinlyApplication}.
 */
public final class Launcher {

    private Launcher() {
    }

    public static void main(String[] args) {
        TiffinlyApplication.main(args);
    }
}
