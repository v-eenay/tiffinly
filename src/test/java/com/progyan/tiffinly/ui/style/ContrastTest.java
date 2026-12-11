package com.progyan.tiffinly.ui.style;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/**
 * Guards the colour tokens against the contrast rule in wiki/design.md: text at
 * least 4.5:1, borders at least 1.5:1. Disabled text is small text, so it meets
 * the same 4.5:1 rule.
 *
 * <p>The test reads the token block, so a value cannot quietly drift below the
 * threshold during a restyle.
 */
class ContrastTest {

    private static final Path CSS = Path.of("src", "main", "resources", "ui", "app.css");
    private static final Pattern TOKEN =
            Pattern.compile("(-(?:ui|status)-[a-z-]+)\\s*:\\s*(#[0-9a-fA-F]{6})");

    @Test
    void textTokensMeetTheFourPointFiveRule() throws IOException {
        Map<String, String> tokens = tokens();

        pair(tokens, "ui-ink", "ui-bg", 4.5);
        pair(tokens, "ui-ink", "ui-surface", 4.5);
        pair(tokens, "ui-muted", "ui-bg", 4.5);
        pair(tokens, "ui-muted", "ui-surface", 4.5);
        pair(tokens, "ui-rail-ink", "ui-rail", 4.5);
        pair(tokens, "ui-secondary", "ui-secondary-soft", 4.5);
        pair(tokens, "ui-secondary", "ui-secondary-hover", 4.5);
        pair(tokens, "ui-secondary", "ui-surface", 4.5);

        literal(tokens, "ui-accent-strong", "#ffffff", 4.5);
        literal(tokens, "ui-accent-deep", "#ffffff", 4.5);

        pair(tokens, "status-pending-ink", "status-pending-bg", 4.5);
        pair(tokens, "status-preparing-ink", "status-preparing-bg", 4.5);
        pair(tokens, "status-ready-ink", "status-ready-bg", 4.5);
        pair(tokens, "status-completed-ink", "status-completed-bg", 4.5);
        pair(tokens, "status-cancelled-ink", "status-cancelled-bg", 4.5);
    }

    @Test
    void disabledTextAndBordersStayVisible() throws IOException {
        Map<String, String> tokens = tokens();

        pair(tokens, "ui-disabled-ink", "ui-disabled-surface", 4.5);
        pair(tokens, "ui-border", "ui-bg", 1.5);
        pair(tokens, "ui-border", "ui-surface", 1.5);
    }

    private static Map<String, String> tokens() throws IOException {
        String css = Files.readString(CSS);
        int start = css.indexOf(".root {");
        assertTrue(start >= 0, "app.css must keep a .root token block");
        int end = css.indexOf('}', start);
        String block = css.substring(start, end);

        Map<String, String> tokens = new HashMap<>();
        Matcher matcher = TOKEN.matcher(block);
        while (matcher.find()) {
            tokens.put(matcher.group(1).substring(1), matcher.group(2));
        }
        return tokens;
    }

    private static void pair(Map<String, String> tokens, String foreground, String background,
                             double minimum) {
        assertToken(tokens, foreground);
        assertToken(tokens, background);
        assertContrast(tokens.get(foreground), tokens.get(background), minimum,
                foreground + " on " + background);
    }

    private static void literal(Map<String, String> tokens, String foreground, String background,
                                double minimum) {
        assertToken(tokens, foreground);
        assertContrast(tokens.get(foreground), background, minimum,
                foreground + " on " + background);
    }

    private static void assertToken(Map<String, String> tokens, String name) {
        assertTrue(tokens.containsKey(name), "app.css is missing the token " + name);
    }

    private static void assertContrast(String foreground, String background, double minimum,
                                       String label) {
        double ratio = ratio(foreground, background);
        assertTrue(ratio >= minimum,
                "%s is %.2f:1, below the required %.1f:1".formatted(label, ratio, minimum));
    }

    private static double ratio(String first, String second) {
        double a = luminance(first);
        double b = luminance(second);
        double lighter = Math.max(a, b);
        double darker = Math.min(a, b);
        return (lighter + 0.05) / (darker + 0.05);
    }

    private static double luminance(String hex) {
        int rgb = Integer.parseInt(hex.substring(1), 16);
        return 0.2126 * channel((rgb >> 16) & 0xff)
                + 0.7152 * channel((rgb >> 8) & 0xff)
                + 0.0722 * channel(rgb & 0xff);
    }

    private static double channel(int value) {
        double channel = value / 255.0;
        return channel <= 0.03928
                ? channel / 12.92
                : Math.pow((channel + 0.055) / 1.055, 2.4);
    }
}
