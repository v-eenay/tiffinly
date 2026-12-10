package com.progyan.tiffinly.hardware.audio;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;

/**
 * Development speaker for a machine without a speech engine: appends each sentence
 * to a text file. It proves the queue and the wording without a speaker and never
 * pretends audio was heard.
 */
public final class FileAnnouncementGateway implements AnnouncementGateway {

    private final Path log;

    public FileAnnouncementGateway(Path log) {
        this.log = log;
    }

    @Override
    public void speak(String text) throws AudioException {
        try {
            Path parent = log.toAbsolutePath().getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            Files.writeString(log, text + System.lineSeparator(), StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException failure) {
            throw new AudioException("could not write the announcement log", failure);
        }
    }

    public Path log() {
        return log;
    }
}
