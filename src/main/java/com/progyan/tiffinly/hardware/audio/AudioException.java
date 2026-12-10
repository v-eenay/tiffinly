package com.progyan.tiffinly.hardware.audio;

/** A speaker, speech engine or sound file that is missing or not usable. */
public class AudioException extends Exception {

    public AudioException(String message) {
        super(message);
    }

    public AudioException(String message, Throwable cause) {
        super(message, cause);
    }
}
