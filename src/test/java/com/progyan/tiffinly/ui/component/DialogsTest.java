package com.progyan.tiffinly.ui.component;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import javafx.application.Platform;
import javafx.scene.control.Alert;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** Every dialog and alert gets the app stylesheet and the shared button style. */
class DialogsTest {

    @BeforeAll
    static void startToolkit() throws Exception {
        CountDownLatch started = new CountDownLatch(1);
        try {
            Platform.startup(started::countDown);
        } catch (IllegalStateException alreadyRunning) {
            started.countDown();
        }
        assertTrue(started.await(15, TimeUnit.SECONDS));
        Platform.setImplicitExit(false);
    }

    @Test
    void aFormDialogUsesTheAppStylesheetAndActionStyle() throws Exception {
        onFx(() -> {
            ButtonType save = new ButtonType("Save", ButtonBar.ButtonData.OK_DONE);
            Dialog<String> dialog = Dialogs.form(null, "Title", new Label("Content"), save,
                    Dialogs.cancel("Cancel"), "action-primary");

            assertTrue(dialog.getDialogPane().getStylesheets().stream()
                            .anyMatch(url -> url.endsWith("/ui/app.css")),
                    "the dialog pane loads app.css");

            var saveButton = dialog.getDialogPane().lookupButton(save);
            assertNotNull(saveButton, "the Save button exists before showing");
            assertTrue(saveButton.getStyleClass().contains("button"),
                    "the Save button has the base style");
            assertTrue(saveButton.getStyleClass().contains("action-primary"),
                    "the Save button has the primary style");
        });
    }

    @Test
    void anAlertUsesTheAppStylesheet() throws Exception {
        onFx(() -> {
            Alert alert = Dialogs.alert(Alert.AlertType.ERROR, null, "Title", "Header");
            assertTrue(alert.getDialogPane().getStylesheets().stream()
                            .anyMatch(url -> url.endsWith("/ui/app.css")),
                    "the alert pane loads app.css");
        });
    }

    @Test
    void nepaliDialogsUseTheDevanagariFace() throws Exception {
        onFx(() -> {
            Dialogs.setNepali(true);
            try {
                Alert alert = Dialogs.alert(Alert.AlertType.INFORMATION, null, "Title", "Header");
                assertTrue(alert.getDialogPane().getStyle().contains("IBM Plex Sans Devanagari"),
                        "a Nepali dialog uses the Devanagari face");
            } finally {
                Dialogs.setNepali(false);
            }

            Alert english = Dialogs.alert(Alert.AlertType.INFORMATION, null, "Title", "Header");
            assertTrue(!english.getDialogPane().getStyle().contains("Devanagari"),
                    "an English dialog keeps IBM Plex Sans");
        });
    }

    private static void onFx(ThrowingRunnable action) throws Exception {
        CountDownLatch done = new CountDownLatch(1);
        Throwable[] failure = new Throwable[1];
        Platform.runLater(() -> {
            try {
                action.run();
            } catch (Throwable throwable) {
                failure[0] = throwable;
            } finally {
                done.countDown();
            }
        });
        assertTrue(done.await(15, TimeUnit.SECONDS), "FX task did not finish");
        if (failure[0] != null) {
            throw new AssertionError(failure[0]);
        }
    }

    @FunctionalInterface
    private interface ThrowingRunnable {
        void run() throws Exception;
    }
}
