package com.progyan.tiffinly.ui.motion;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import javafx.scene.layout.Region;
import javafx.util.Duration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** The motion tokens are short, and reduced motion lands on the end state at once. */
class MotionTest {

    @AfterEach
    void restore() {
        Motion.setReduced(false);
    }

    @Test
    void tokensAreShort() {
        assertEquals(Duration.millis(120), Motion.FAST);
        assertEquals(Duration.millis(180), Motion.BASE);
    }

    @Test
    void reducedMotionShowsTheFinalStateWithoutAnimation() {
        Motion.setReduced(true);
        Region node = new Region();
        node.setOpacity(0);

        Motion.fadeIn(node);
        assertEquals(1, node.getOpacity(), "a fade in ends fully visible");

        Motion.popIn(node);
        assertEquals(1, node.getOpacity());
        assertEquals(1, node.getScaleX(), "a card ends at its real size");

        boolean[] ran = new boolean[1];
        Motion.fadeOut(node, () -> ran[0] = true);
        assertEquals(0, node.getOpacity());
        assertTrue(ran[0], "the removal runs at once");
    }

    @Test
    void motionIsOnByDefault() {
        assertFalse(Motion.reduced());
    }
}
