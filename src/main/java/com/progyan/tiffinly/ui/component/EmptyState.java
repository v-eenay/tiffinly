package com.progyan.tiffinly.ui.component;

import com.progyan.tiffinly.ui.i18n.Strings;
import com.progyan.tiffinly.ui.icons.Icon;
import com.progyan.tiffinly.ui.icons.Lucide;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Label;
import javafx.scene.layout.VBox;

/**
 * The one empty state: a quiet icon, a short heading, one sentence and, when the
 * screen can offer one, a next action.
 *
 * <p>Labels bind to the bundle, so a language switch relabels a state that is
 * already on screen.
 */
public final class EmptyState extends VBox {

    public EmptyState(Strings strings, Icon icon, String titleKey, String messageKey) {
        this(strings, icon, titleKey, messageKey, null);
    }

    public EmptyState(Strings strings, Icon icon, String titleKey, String messageKey,
                      Node action) {
        setAlignment(Pos.CENTER);
        setSpacing(8);
        getStyleClass().add("empty-state");

        Node glyph = Lucide.icon(icon, 28);
        glyph.getStyleClass().add("empty-icon");

        Label title = new Label();
        title.textProperty().bind(strings.bind(titleKey));
        title.getStyleClass().add("empty-title");

        Label message = new Label();
        message.textProperty().bind(strings.bind(messageKey));
        message.getStyleClass().add("hint");
        message.setWrapText(true);
        message.setMaxWidth(420);
        message.setAlignment(Pos.CENTER);

        getChildren().addAll(glyph, title, message);
        if (action != null) {
            getChildren().add(action);
        }
    }
}
