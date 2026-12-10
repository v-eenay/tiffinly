package com.progyan.tiffinly.ui.screen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.progyan.tiffinly.hardware.printer.PrintService;
import com.progyan.tiffinly.settings.PaymentMode;
import com.progyan.tiffinly.settings.ReceiptMode;
import com.progyan.tiffinly.settings.SettingsService;
import com.progyan.tiffinly.settings.SettingsSnapshot;
import com.progyan.tiffinly.ui.demo.DemoStore;
import com.progyan.tiffinly.ui.i18n.Strings;
import com.progyan.tiffinly.ui.motion.Motion;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.LocalTime;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import javafx.application.Platform;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleButton;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/** Settings on screen: stored values load, edits save, bad input stops first, language mirrors. */
class SettingsViewTest {

    private static final SettingsSnapshot SNAPSHOT = new SettingsSnapshot(
            "Tiffinly Canteen",
            LocalTime.of(3, 30),
            ReceiptMode.DETAILED,
            "Thank you",
            PaymentMode.CASH,
            true,
            false,
            12,
            "D:/backups",
            30);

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
    void showsTheStoredSettings() throws Exception {
        SettingsView view = open(new Strings(Locale.ENGLISH));

        onFx(() -> {
            assertEquals("Tiffinly Canteen", text(view, "#business-name").getText());
            assertEquals("03:30", text(view, "#day-cutoff").getText());
            assertEquals("Thank you", text(view, "#receipt-footer").getText());
            assertEquals("D:/backups", text(view, "#backup-dir").getText());
        });
    }

    @Test
    void savesEditedValues() throws Exception {
        SettingsService settings = mockService();
        SettingsView view = open(new Strings(Locale.ENGLISH), settings);

        onFx(() -> {
            text(view, "#business-name").setText("Canteen Two");
            text(view, "#day-cutoff").setText("03:30");
            ((Button) view.lookup(".save-settings")).fire();
        });

        ArgumentCaptor<SettingsSnapshot> saved = ArgumentCaptor.forClass(SettingsSnapshot.class);
        verify(settings, timeout(2000)).save(saved.capture());

        assertEquals("Canteen Two", saved.getValue().businessName());
        assertEquals(LocalTime.of(3, 30), saved.getValue().businessDayCutoff());
    }

    @Test
    void rejectsABadCutoffBeforeCallingTheService() throws Exception {
        SettingsService settings = mockService();
        SettingsView view = open(new Strings(Locale.ENGLISH), settings);

        onFx(() -> {
            text(view, "#day-cutoff").setText("25:99");
            ((Button) view.lookup(".save-settings")).fire();
        });

        onFx(() -> {
            Label status = (Label) view.lookup("#settings-status");
            assertNotNull(status);
            assertEquals("Enter the cutoff as HH:mm, for example 00:00.", status.getText());
        });
        verify(settings, never()).save(any());
    }

    @Test
    void languageToggleChangesTheInterfaceLanguage() throws Exception {
        Strings strings = new Strings(Locale.ENGLISH);
        SettingsView view = open(strings);

        onFx(() -> {
            ToggleButton nepali = (ToggleButton) view.lookupAll(".filter-button").toArray()[1];
            nepali.fire();
        });

        onFx(() -> assertEquals("ne", strings.locale().getLanguage()));
    }

    @Test
    void reduceMotionAppliesAtOnceAndSaves() throws Exception {
        SettingsService settings = mockService();
        SettingsView view = open(new Strings(Locale.ENGLISH), settings);
        CheckBox reduce = (CheckBox) view.lookup("#reduce-motion");

        onFx(reduce::fire);

        assertTrue(Motion.reduced(), "the screen stops animating before the save");
        verify(settings, timeout(2000)).saveReduceMotion(true);

        onFx(reduce::fire);
        verify(settings, timeout(2000)).saveReduceMotion(false);
        Motion.setReduced(false);
    }

    // --- harness --------------------------------------------------------------

    private static SettingsService mockService() {
        SettingsService settings = mock(SettingsService.class);
        when(settings.current()).thenReturn(SNAPSHOT);
        when(settings.save(any())).thenAnswer(call -> call.getArgument(0));
        return settings;
    }

    private SettingsView open(Strings strings) throws Exception {
        return open(strings, mockService());
    }

    private SettingsView open(Strings strings, SettingsService settings) throws Exception {
        return open(strings, settings, mock(PrintService.class));
    }

    @Test
    void theTestPrintButtonSendsAPageAndReportsTheResult() throws Exception {
        PrintService printService = mock(PrintService.class);
        SettingsView view = open(new Strings(Locale.ENGLISH), mockService(), printService);

        onFx(() -> ((Button) view.lookup("#test-print")).fire());

        verify(printService, timeout(2000)).testPrint();
        onFx(() -> assertEquals("Test print sent to the printer.",
                ((Label) view.lookup("#settings-status")).getText()));
    }

    @Test
    void aFailedTestPrintShowsAShortReason() throws Exception {
        PrintService printService = mock(PrintService.class);
        org.mockito.Mockito.doThrow(new com.progyan.tiffinly.hardware.printer.PrinterException("offline"))
                .when(printService).testPrint();
        SettingsView view = open(new Strings(Locale.ENGLISH), mockService(), printService);

        onFx(() -> ((Button) view.lookup("#test-print")).fire());

        awaitStatus(view, "The test print failed. Check the printer.");
    }

    private static void awaitStatus(SettingsView view, String expected) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (System.nanoTime() < deadline) {
            String[] text = new String[1];
            onFx(() -> text[0] = ((Label) view.lookup("#settings-status")).getText());
            if (expected.equals(text[0])) {
                return;
            }
            Thread.sleep(25);
        }
        org.junit.jupiter.api.Assertions.fail("status never became: " + expected);
    }

    private SettingsView open(Strings strings, SettingsService settings,
                              PrintService printService) throws Exception {
        DemoStore demo = new DemoStore(
                Files.createDirectories(Path.of("target", "settings-view-test", UUID.randomUUID().toString()))
                        .resolve("demo-state.tsv"),
                Clock.systemDefaultZone());
        SettingsView[] holder = new SettingsView[1];
        onFx(() -> {
            SettingsView view = new SettingsView(strings, settings, printService, demo, () -> {});
            Scene scene = new Scene(view, 1024, 700);
            scene.getStylesheets().add(
                    SettingsViewTest.class.getResource("/ui/app.css").toExternalForm());
            view.applyCss();
            view.layout();
            holder[0] = view;
        });
        return holder[0];
    }

    private static TextField text(SettingsView view, String id) {
        return (TextField) view.lookup(id);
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
