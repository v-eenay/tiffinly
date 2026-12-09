package com.progyan.tiffinly.ui.motion;

import javafx.animation.FadeTransition;
import javafx.animation.Interpolator;
import javafx.animation.ParallelTransition;
import javafx.animation.ScaleTransition;
import javafx.scene.Node;
import javafx.util.Duration;

/**
 * The motion system: two short durations and one ease-out curve.
 *
 * <p>This is an operations tool, so motion is small and quick. Screens fade in
 * over the base time, a confirmation card pops in, and a dismissal fades out in
 * the fast time. When reduced motion is on, every call lands on the end state at
 * once, so no animation plays.
 */
public final class Motion {

    /** For a dismissal or a small change. */
    public static final Duration FAST = Duration.millis(120);

    /** For a screen change or a card that appears. */
    public static final Duration BASE = Duration.millis(180);

    private static final Interpolator EASE_OUT = Interpolator.SPLINE(0.2, 0, 0, 1);

    private static volatile boolean reduced;

    private Motion() {
    }

    /** Turn animation off and on; the Settings screen owns this switch. */
    public static void setReduced(boolean value) {
        reduced = value;
    }

    public static boolean reduced() {
        return reduced;
    }

    /** Fade a node in from transparent, over the base time. */
    public static void fadeIn(Node node) {
        if (reduced) {
            node.setOpacity(1);
            return;
        }
        FadeTransition fade = new FadeTransition(BASE, node);
        fade.setFromValue(0);
        fade.setToValue(1);
        fade.setInterpolator(EASE_OUT);
        fade.play();
    }

    /** Fade a node out, then run the action that removes it. */
    public static void fadeOut(Node node, Runnable afterwards) {
        if (reduced) {
            node.setOpacity(0);
            afterwards.run();
            return;
        }
        FadeTransition fade = new FadeTransition(FAST, node);
        fade.setFromValue(node.getOpacity());
        fade.setToValue(0);
        fade.setInterpolator(EASE_OUT);
        fade.setOnFinished(event -> afterwards.run());
        fade.play();
    }

    /** Scale and fade a card in, without moving any control the pointer uses. */
    public static void popIn(Node node) {
        node.setOpacity(reduced ? 1 : 0);
        node.setScaleX(reduced ? 1 : 0.96);
        node.setScaleY(reduced ? 1 : 0.96);
        if (reduced) {
            return;
        }
        ScaleTransition scale = new ScaleTransition(BASE, node);
        scale.setToX(1);
        scale.setToY(1);
        scale.setInterpolator(EASE_OUT);

        FadeTransition fade = new FadeTransition(BASE, node);
        fade.setToValue(1);
        fade.setInterpolator(EASE_OUT);

        new ParallelTransition(scale, fade).play();
    }

    /** Bring a changed element up from a light tint, so the eye finds it. */
    public static void highlight(Node node) {
        if (reduced) {
            node.setOpacity(1);
            return;
        }
        node.setOpacity(0.35);
        FadeTransition fade = new FadeTransition(BASE, node);
        fade.setToValue(1);
        fade.setInterpolator(EASE_OUT);
        fade.play();
    }
}
