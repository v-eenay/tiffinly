package com.progyan.tiffinly.hardware.audio;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeUnit;

/**
 * Windows speech through the built-in SAPI engine, in a child PowerShell process.
 *
 * <p>The specification leaves OS speech versus recorded clips open, so the choice
 * sits behind the gateway. No extra package is needed and speech works offline. A
 * missing voice or a stopped process becomes an {@link AudioException}; the caller
 * shows a small warning and the order is untouched.
 */
public final class SapiSpeechGateway implements AnnouncementGateway {

    private static final long SPEAK_TIMEOUT_SECONDS = 30;

    @Override
    public void speak(String text) throws AudioException {
        String script = "Add-Type -AssemblyName System.Speech;"
                + " $s = New-Object System.Speech.Synthesis.SpeechSynthesizer;"
                + " $s.Speak('" + escape(text) + "')";
        ProcessBuilder builder = new ProcessBuilder(
                "powershell.exe", "-NoProfile", "-NonInteractive", "-Command", script);
        builder.redirectErrorStream(true);
        try {
            Process process = builder.start();
            // Wait first: a wedged engine must not hold the announcement worker open
            // forever, and the output pipe is far too small to fill before exit.
            if (!process.waitFor(SPEAK_TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
                process.destroyForcibly();
                throw new AudioException("the speech process did not finish");
            }
            String output = new String(process.getInputStream().readAllBytes(),
                    StandardCharsets.UTF_8).trim();
            if (process.exitValue() != 0) {
                throw new AudioException("speech failed: "
                        + (output.isEmpty() ? "exit " + process.exitValue() : output));
            }
        } catch (IOException failure) {
            throw new AudioException("could not start the speech process", failure);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new AudioException("speech was interrupted", interrupted);
        }
    }

    /** A PowerShell single-quoted string escapes its quote by doubling it. */
    private static String escape(String text) {
        return text.replace("'", "''");
    }
}
