package com.progyan.tiffinly.hardware.audio;

/** The one wording rule for a ready announcement. English, digits spoken alone. */
final class AnnouncementText {

    private AnnouncementText() {
    }

    /**
     * {@code Token number 0 0 7 is ready.} Digits are separate so 007 and 700 can
     * never be confused, as the default in {@code wiki/hardware.md} requires.
     */
    static String ready(int tokenNo) {
        String digits = "%03d".formatted(tokenNo);
        StringBuilder spoken = new StringBuilder("Token number ");
        for (int index = 0; index < digits.length(); index++) {
            if (index > 0) {
                spoken.append(' ');
            }
            spoken.append(digits.charAt(index));
        }
        return spoken.append(" is ready.").toString();
    }
}
