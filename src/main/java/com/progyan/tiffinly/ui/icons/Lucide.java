package com.progyan.tiffinly.ui.icons;

import javafx.scene.Group;
import javafx.scene.Node;
import javafx.scene.layout.StackPane;
import javafx.scene.paint.Color;
import javafx.scene.shape.Circle;
import javafx.scene.shape.Line;
import javafx.scene.shape.Rectangle;
import javafx.scene.shape.SVGPath;
import javafx.scene.shape.Shape;
import javafx.scene.shape.StrokeLineCap;
import javafx.scene.shape.StrokeLineJoin;

/**
 * Lucide icons as stroke shapes, bundled as path data so the UI stays offline and
 * sharp at any scale.
 *
 * <p>Lucide draws on a 24px grid; the shapes are grouped, scaled to the requested
 * size and centred in a fixed box. Colour comes from the stylesheet
 * (`.lucide-shape`), so an icon inherits the rail, active or body ink.
 */
public final class Lucide {

    private static final double GRID = 24;
    private static final Color FALLBACK_INK = Color.web("#252823");

    private Lucide() {
    }

    public static Node icon(Icon icon, double size) {
        Group group = switch (icon) {
            case CART -> group(
                    path("M2.05 2.05h2l2.66 12.42a2 2 0 0 0 2 1.58h9.78a2 2 0 0 0 1.95-1.57l1.65-7.43H5.12"),
                    circle(8, 21, 1),
                    circle(19, 21, 1));
            case CLIPBOARD_LIST -> group(
                    rect(8, 2, 8, 4, 1),
                    path("M16 4h2a2 2 0 0 1 2 2v14a2 2 0 0 1-2 2H6a2 2 0 0 1-2-2V6a2 2 0 0 1 2-2h2"),
                    path("M12 11h4"),
                    path("M12 16h4"),
                    path("M8 11h.01"),
                    path("M8 16h.01"));
            case CHEF_HAT -> group(
                    path("M17 21a1 1 0 0 0 1-1v-5.35c0-.457.316-.844.727-1.041a4 4 0 0 0-2.134-7.589"
                            + " 5 5 0 0 0-9.186 0 4 4 0 0 0-2.134 7.588c.411.198.727.585.727 1.041V20a1 1 0 0 0 1 1Z"),
                    path("M6 17h12"));
            case BANKNOTE -> group(
                    rect(2, 6, 20, 12, 2),
                    circle(12, 12, 2),
                    path("M6 12h.01M18 12h.01"));
            case CHART_COLUMN -> group(
                    path("M3 3v16a2 2 0 0 0 2 2h16"),
                    path("M18 17V9"),
                    path("M13 17V5"),
                    path("M8 17v-3"));
            case UTENSILS -> group(
                    path("m16 2-2.3 2.3a3 3 0 0 0 0 4.2l1.8 1.8a3 3 0 0 0 4.2 0L22 8"),
                    path("M15 15 3.3 3.3a4.2 4.2 0 0 0 0 6l7.3 7.3c.7.7 2 .7 2.8 0L15 15Zm0 0 7 7"),
                    path("m2.1 21.8 6.4-6.3"),
                    path("m19 5-7 7"));
            case SETTINGS -> group(
                    path("M12.22 2h-.44a2 2 0 0 0-2 2v.18a2 2 0 0 1-1 1.73l-.43.25a2 2 0 0 1-2 0l-.15-.08"
                            + "a2 2 0 0 0-2.73.73l-.22.38a2 2 0 0 0 .73 2.73l.15.1a2 2 0 0 1 1 1.72v.51a2 2 0 0 1-1 1.74"
                            + "l-.15.09a2 2 0 0 0-.73 2.73l.22.38a2 2 0 0 0 2.73.73l.15-.08a2 2 0 0 1 2 0l.43.25"
                            + "a2 2 0 0 1 1 1.73V20a2 2 0 0 0 2 2h.44a2 2 0 0 0 2-2v-.18a2 2 0 0 1 1-1.73l.43-.25"
                            + "a2 2 0 0 1 2 0l.15.08a2 2 0 0 0 2.73-.73l.22-.39a2 2 0 0 0-.73-2.73l-.15-.08"
                            + "a2 2 0 0 1-1-1.74v-.5a2 2 0 0 1 1-1.74l.15-.09a2 2 0 0 0 .73-2.73l-.22-.38"
                            + "a2 2 0 0 0-2.73-.73l-.15.08a2 2 0 0 1-2 0l-.43-.25a2 2 0 0 1-1-1.73V4a2 2 0 0 0-2-2z"),
                    circle(12, 12, 3));
            case MONITOR -> group(
                    rect(2, 3, 20, 14, 2),
                    line(8, 21, 16, 21),
                    line(12, 17, 12, 21));
            case SEARCH -> group(
                    circle(11, 11, 8),
                    path("m21 21-4.3-4.3"));
            case PRINTER -> group(
                    path("M6 18H4a2 2 0 0 1-2-2v-5a2 2 0 0 1 2-2h16a2 2 0 0 1 2 2v5a2 2 0 0 1-2 2h-2"),
                    path("M6 9V3a1 1 0 0 1 1-1h10a1 1 0 0 1 1 1v6"),
                    rect(6, 14, 12, 8, 1));
            case VOLUME -> group(
                    path("M11 4.702a.705.705 0 0 0-1.203-.498L6.413 7.587A1.4 1.4 0 0 1 5.416 8H3"
                            + "a1 1 0 0 0-1 1v6a1 1 0 0 0 1 1h2.416a1.4 1.4 0 0 1 .997.413l3.383 3.384"
                            + "A.705.705 0 0 0 11 19.298z"),
                    path("M16 9a5 5 0 0 1 0 6"),
                    path("M19.364 18.364a9 9 0 0 0 0-12.728"));
        };

        group.getStyleClass().add("lucide");
        group.setScaleX(size / GRID);
        group.setScaleY(size / GRID);

        StackPane box = new StackPane(group);
        box.getStyleClass().add("icon");
        box.setMinSize(size, size);
        box.setPrefSize(size, size);
        box.setMaxSize(size, size);
        box.setMouseTransparent(true);
        return box;
    }

    private static Group group(Shape... shapes) {
        return new Group(shapes);
    }

    private static SVGPath path(String data) {
        SVGPath path = new SVGPath();
        path.setContent(data);
        return style(path);
    }

    private static Rectangle rect(double x, double y, double width, double height, double radius) {
        Rectangle rect = new Rectangle(x, y, width, height);
        rect.setArcWidth(radius * 2);
        rect.setArcHeight(radius * 2);
        return style(rect);
    }

    private static Circle circle(double x, double y, double radius) {
        return style(new Circle(x, y, radius));
    }

    private static Line line(double startX, double startY, double endX, double endY) {
        return style(new Line(startX, startY, endX, endY));
    }

    private static <T extends Shape> T style(T shape) {
        shape.setFill(Color.TRANSPARENT);
        shape.setStroke(FALLBACK_INK);
        shape.setStrokeWidth(2);
        shape.setStrokeLineCap(StrokeLineCap.ROUND);
        shape.setStrokeLineJoin(StrokeLineJoin.ROUND);
        shape.getStyleClass().add("lucide-shape");
        return shape;
    }
}
