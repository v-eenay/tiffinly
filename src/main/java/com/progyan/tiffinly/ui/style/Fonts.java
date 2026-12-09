package com.progyan.tiffinly.ui.style;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import javafx.scene.text.Font;

/**
 * Loads the bundled IBM Plex families once, before the first scene.
 *
 * <p>The fonts ship with the application (SIL Open Font License) so the UI looks
 * the same on a machine that has never installed them. If a file is missing the
 * stylesheet falls back to the system UI font; nothing else depends on the load.
 */
public final class Fonts {

    private static final List<String> FILES = List.of(
            "IBMPlexSans-Regular",
            "IBMPlexSans-Medium",
            "IBMPlexSans-SemiBold",
            "IBMPlexSans-Bold",
            "IBMPlexMono-Regular",
            "IBMPlexMono-Medium",
            "IBMPlexMono-SemiBold",
            "IBMPlexSansDevanagari-Regular",
            "IBMPlexSansDevanagari-Medium",
            "IBMPlexSansDevanagari-SemiBold",
            "IBMPlexSansDevanagari-Bold");

    private static boolean loaded;

    private Fonts() {
    }

    public static synchronized void load() {
        if (loaded) {
            return;
        }
        for (String file : FILES) {
            try (InputStream stream = Fonts.class.getResourceAsStream("/ui/fonts/" + file + ".ttf")) {
                if (stream != null) {
                    Font.loadFont(stream, 13);
                }
            } catch (IOException ignored) {
                // Fall back to the system font; the UI must still open.
            }
        }
        loaded = true;
    }
}
