package com.progyan.tiffinly.ui.screen;

/**
 * A kept screen that reads its data again each time the shell shows it.
 *
 * <p>The shell builds a screen once and keeps it. Without this call a screen would
 * keep the data of its first visit, so a menu edit, a sale or a session change would
 * not show on it. The first read stays in the constructor; {@link #onShown()} runs
 * only on a later visit, and it must keep the shown state in place.
 */
public interface ShownView {

    /** Called when the shell shows this screen again. Must run on the FX thread. */
    void onShown();
}
