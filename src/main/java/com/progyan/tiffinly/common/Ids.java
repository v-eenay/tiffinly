package com.progyan.tiffinly.common;

import java.security.SecureRandom;
import java.util.UUID;

/**
 * Identity for new rows: UUIDv7 as text, generated in Java.
 *
 * <p>Time-ordered by construction. Ordering is a storage convenience, never a
 * business rule; an ID is not a number an operator sees.
 */
public final class Ids {

    private static final SecureRandom RANDOM = new SecureRandom();

    private Ids() {
    }

    public static String newId() {
        long millis = System.currentTimeMillis();
        byte[] random = new byte[10];
        RANDOM.nextBytes(random);

        long msb = (millis & 0xFFFF_FFFF_FFFFL) << 16;
        msb |= 0x7000L;
        msb |= (long) (random[0] & 0x0F) << 8;
        msb |= random[1] & 0xFF;

        long lsb = 0x8000_0000_0000_0000L;
        for (int i = 2; i < 10; i++) {
            lsb |= (long) (random[i] & 0xFF) << ((9 - i) * 8);
        }

        return new UUID(msb, lsb).toString();
    }
}
