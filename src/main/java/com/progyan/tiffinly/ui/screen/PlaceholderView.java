package com.progyan.tiffinly.ui.screen;

import com.progyan.tiffinly.ui.i18n.Strings;
import com.progyan.tiffinly.ui.shell.ViewId;
import javafx.scene.control.Label;
import javafx.scene.layout.VBox;

import java.util.Locale;

/**
 * A screen whose feature has not been built yet: its title, a "not built yet"
 * chip and what the screen will do.
 *
 * <p>It exists so the rail, the shortcuts and the operator's muscle memory do
 * not change when the real view arrives. It holds no state and no behavior.
 */
public final class PlaceholderView extends VBox {

    public PlaceholderView(ViewId id, Strings strings) {
        getStyleClass().addAll("surface", "placeholder");

        Label title = new Label();
        title.textProperty().bind(strings.bind(id.labelKey()));
        title.getStyleClass().add("view-title");

        Label chip = new Label();
        chip.textProperty().bind(strings.bind("ui.placeholder.chip"));
        chip.getStyleClass().add("chip");

        Label body = new Label();
        body.textProperty().bind(strings.bind(
                "placeholder." + id.name().toLowerCase(Locale.ROOT) + ".body"));
        body.setWrapText(true);

        Label note = new Label();
        note.textProperty().bind(strings.bind("placeholder.note"));
        note.getStyleClass().add("hint");
        note.setWrapText(true);

        setMaxHeight(USE_PREF_SIZE);
        getChildren().addAll(title, chip, body, note);
    }
}
