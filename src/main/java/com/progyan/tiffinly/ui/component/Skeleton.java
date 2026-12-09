package com.progyan.tiffinly.ui.component;

import javafx.geometry.Pos;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

/**
 * Quiet placeholder shapes shown while a screen loads.
 *
 * <p>The shapes have no text and no motion. They hold the space the content will
 * take, so the screen does not jump when the load finishes. A screen swaps the
 * skeleton out as soon as its data arrives, or when the load fails and an error
 * with Retry takes its place.
 */
public final class Skeleton extends VBox {

    private Skeleton() {
        getStyleClass().add("skeleton");
        setAlignment(Pos.TOP_LEFT);
    }

    /** Rows of a list or table that is still loading. */
    public static Skeleton rows(int count) {
        Skeleton skeleton = new Skeleton();
        for (int index = 0; index < count; index++) {
            Region label = new Region();
            label.getStyleClass().add("skeleton-bar");
            HBox.setHgrow(label, Priority.ALWAYS);

            Region value = new Region();
            value.getStyleClass().addAll("skeleton-bar", "short");

            HBox row = new HBox(12, label, value);
            row.getStyleClass().add("skeleton-row");
            row.setAlignment(Pos.CENTER_LEFT);
            skeleton.getChildren().add(row);
        }
        return skeleton;
    }

    /** Rows of three cards for a product grid that is still loading. */
    public static Skeleton cards(int count) {
        Skeleton skeleton = new Skeleton();
        HBox row = null;
        for (int index = 0; index < count; index++) {
            if (index % 3 == 0) {
                row = new HBox(10);
                row.getStyleClass().add("skeleton-row");
                skeleton.getChildren().add(row);
            }
            Region card = new Region();
            card.getStyleClass().add("skeleton-card");
            card.setMinHeight(96);
            card.setMaxWidth(Double.MAX_VALUE);
            HBox.setHgrow(card, Priority.ALWAYS);
            row.getChildren().add(card);
        }
        return skeleton;
    }
}
