package com.progyan.tiffinly.hardware.audio;

/**
 * The only place speech reaches the speaker.
 *
 * <p>A call blocks until the sentence is spoken, so it runs on the announcement
 * worker, never on the JavaFX thread and never inside a database transaction.
 */
public interface AnnouncementGateway {

    void speak(String text) throws AudioException;
}
