package com.progyan.tiffinly.hardware.printer;

import java.io.ByteArrayOutputStream;

/**
 * ESC/POS bytes for a receipt document: initialize, alignment, double size for the
 * token, bold where asked, three feed lines and a partial cut.
 *
 * <p>The command set is generic; the exact model, code page and cut behavior must be
 * verified on the real printer. Text outside ASCII is replaced with {@code ?} because
 * no code page is chosen yet.
 */
public final class EscPosEncoder {

    static final byte ESC = 0x1B;
    static final byte GS = 0x1D;
    static final byte LF = 0x0A;

    public byte[] encode(ReceiptDocument document) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        // ESC @: reset the printer to its defaults.
        out.write(ESC);
        out.write('@');
        for (ReceiptLine line : document.lines()) {
            out.write(ESC);
            out.write('a');
            out.write(alignment(line.align()));
            out.write(GS);
            out.write('!');
            out.write(line.size() == ReceiptLine.Size.DOUBLE ? 0x11 : 0x00);
            out.write(ESC);
            out.write('E');
            out.write(line.bold() ? 1 : 0);
            writeText(out, line.text());
            out.write(LF);
        }
        // Return to normal size, feed paper, then partial cut.
        out.write(GS);
        out.write('!');
        out.write(0x00);
        out.write(ESC);
        out.write('a');
        out.write(0);
        for (int index = 0; index < 3; index++) {
            out.write(LF);
        }
        out.write(GS);
        out.write('V');
        out.write(0);
        return out.toByteArray();
    }

    private static int alignment(ReceiptLine.Align align) {
        return switch (align) {
            case LEFT -> 0;
            case CENTER -> 1;
            case RIGHT -> 2;
        };
    }

    private static void writeText(ByteArrayOutputStream out, String text) {
        for (int index = 0; index < text.length(); index++) {
            char character = text.charAt(index);
            out.write(character < 128 ? character : '?');
        }
    }
}
