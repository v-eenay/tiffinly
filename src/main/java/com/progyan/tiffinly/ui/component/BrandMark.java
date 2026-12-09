package com.progyan.tiffinly.ui.component;

import javafx.scene.canvas.Canvas;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.image.Image;
import javafx.scene.layout.Region;
import javafx.scene.paint.Color;
import javafx.scene.shape.ArcType;
import javafx.scene.shape.StrokeLineCap;

/**
 * The Tiffinly mark: a steam bowl on the herb-green tile.
 *
 * <p>It is drawn with shapes rather than an image file, so the rail and the
 * window icon share one source and stay sharp at any size. The tile is the
 * strong accent green, the bowl and steam are paper.
 */
public final class BrandMark extends Region {

    private static final Color TILE = Color.web("#5e6b44");
    private static final Color INK = Color.web("#f3f1e9");

    public BrandMark(double size) {
        Canvas canvas = new Canvas(size, size);
        draw(canvas.getGraphicsContext2D(), size);
        getChildren().add(canvas);
        setMinSize(size, size);
        setPrefSize(size, size);
        setMaxSize(size, size);
    }

    /** The same mark as an image, for the window icon. */
    public static Image icon(double size) {
        Canvas canvas = new Canvas(size, size);
        draw(canvas.getGraphicsContext2D(), size);
        return canvas.snapshot(null, null);
    }

    private static void draw(GraphicsContext graphics, double size) {
        graphics.setFill(TILE);
        graphics.fillRoundRect(0, 0, size, size, size * 0.24, size * 0.24);

        graphics.setStroke(INK);
        graphics.setLineWidth(Math.max(1.4, size * 0.06));
        graphics.setLineCap(StrokeLineCap.ROUND);

        // Steam: two short curls above the rim.
        graphics.beginPath();
        graphics.moveTo(size * 0.42, size * 0.30);
        graphics.quadraticCurveTo(size * 0.36, size * 0.38, size * 0.42, size * 0.46);
        graphics.moveTo(size * 0.58, size * 0.26);
        graphics.quadraticCurveTo(size * 0.52, size * 0.35, size * 0.58, size * 0.44);
        graphics.stroke();

        // Bowl: the bottom half of a circle, with its rim.
        graphics.strokeArc(size * 0.20, size * 0.50, size * 0.60, size * 0.36,
                180, 180, ArcType.OPEN);
        graphics.strokeLine(size * 0.16, size * 0.50, size * 0.84, size * 0.50);
    }
}
