package com.progyan.tiffinly.hardware.printer;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.Test;

/** ESC/POS bytes: initialize, align, size, bold, feed and cut. */
class EscPosEncoderTest {

    private static final byte ESC = 0x1B;
    private static final byte GS = 0x1D;
    private static final byte LF = 0x0A;

    private final EscPosEncoder encoder = new EscPosEncoder();

    @Test
    void writesInitAlignmentSizeBoldFeedAndCut() {
        ReceiptDocument document = new ReceiptDocument(List.of(
                ReceiptLine.centered("Canteen"),
                ReceiptLine.token("12"),
                ReceiptLine.right("Rs 80.00")));

        byte[] bytes = encoder.encode(document);
        String text = new String(bytes, StandardCharsets.ISO_8859_1);

        assertThat(bytes[0]).isEqualTo(ESC);
        assertThat(bytes[1]).isEqualTo((byte) '@');
        assertThat(text).contains("Canteen").contains("12").contains("Rs 80.00");
        assertThat(contains(bytes, new byte[] {ESC, 'a', 1})).as("center alignment").isTrue();
        assertThat(contains(bytes, new byte[] {ESC, 'a', 2})).as("right alignment").isTrue();
        assertThat(contains(bytes, new byte[] {GS, '!', 0x11})).as("double size").isTrue();
        assertThat(contains(bytes, new byte[] {ESC, 'E', 1})).as("bold on").isTrue();
        assertThat(tail(bytes, 12)).containsExactly(
                GS, '!', 0, ESC, 'a', 0, LF, LF, LF, GS, 'V', 0);
    }

    @Test
    void replacesCharactersOutsideAsciiInsteadOfFailing() {
        byte[] bytes = encoder.encode(
                new ReceiptDocument(List.of(ReceiptLine.centered("मोमो"))));

        assertThat(new String(bytes, StandardCharsets.ISO_8859_1)).contains("???");
    }

    private static boolean contains(byte[] haystack, byte[] needle) {
        for (int start = 0; start + needle.length <= haystack.length; start++) {
            boolean match = true;
            for (int offset = 0; offset < needle.length; offset++) {
                if (haystack[start + offset] != needle[offset]) {
                    match = false;
                    break;
                }
            }
            if (match) {
                return true;
            }
        }
        return false;
    }

    private static byte[] tail(byte[] bytes, int length) {
        byte[] tail = new byte[length];
        System.arraycopy(bytes, bytes.length - length, tail, 0, length);
        return tail;
    }
}
