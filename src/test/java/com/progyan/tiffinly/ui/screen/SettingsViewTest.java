package com.progyan.tiffinly.ui.screen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.progyan.tiffinly.backup.BackupException;
import com.progyan.tiffinly.backup.BackupService;
import com.progyan.tiffinly.hardware.audio.AnnouncementService;
import com.progyan.tiffinly.hardware.audio.AudioException;
import com.progyan.tiffinly.hardware.printer.PrinterException;
import com.progyan.tiffinly.hardware.printer.PrintService;
import com.progyan.tiffinly.settings.PaymentMode;
import com.progyan.tiffinly.settings.ReceiptMode;
import com.progyan.tiffinly.settings.SettingsService;
import com.progyan.tiffinly.settings.SettingsSnapshot;
import com.progyan.tiffinly.ui.i18n.Strings;
import com.progyan.tiffinly.ui.motion.Motion;
import java.nio.file.Path;
import java.time.LocalTime;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import javafx.application.Platform;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ChoiceBox;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleButton;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/**
 * Settings on screen: stored values load, edits save, bad input stops first, language
 * mirrors, and every device or backup action reports its result in the status line.
 */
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
            1,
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
    void anEditRaisesTheUnsavedMarkerAndSavingClearsIt() throws Exception {
        SettingsService settings = mock(SettingsService.class);
        java.util.concurrent.atomic.AtomicReference<SettingsSnapshot> stored =
                new java.util.concurrent.atomic.AtomicReference<>(SNAPSHOT);
        when(settings.current()).thenAnswer(ignored -> stored.get());
        when(settings.save(any())).thenAnswer(invocation -> {
            stored.set(invocation.getArgument(0));
            return invocation.getArgument(0);
        });

        SettingsView view = open(new Strings(Locale.ENGLISH), settings,
                mock(PrintService.class));

        onFx(() -> {
            Label marker = (Label) view.lookup("#settings-unsaved");
            assertFalse(marker.isVisible(), "an untouched form is not marked");
            text(view, "#business-name").setText("Another canteen");
            assertTrue(marker.isVisible(), "an edit raises the marker");
        });

        onFx(() -> ((Button) view.lookup(".save-settings")).fire());
        awaitStatus(view, "Settings saved.");

        onFx(() -> assertFalse(((Label) view.lookup("#settings-unsaved")).isVisible(),
                "a saved form drops the marker"));
    }

    @Test
    void showsTheStoredSettings() throws Exception {
        SettingsView view = open(new Strings(Locale.ENGLISH));

        onFx(() -> {
            assertEquals("Tiffinly Canteen", text(view, "#business-name").getText());
            assertEquals("03:30", text(view, "#day-cutoff").getText());
            assertEquals("Thank you", text(view, "#receipt-footer").getText());
            assertEquals("D:/backups", text(view, "#backup-dir").getText());
            assertEquals(1, ((ChoiceBox<?>) view.lookup("#board-screen")).getValue(),
                    "the stored screen index is selected");
            assertNull(view.lookup(".reset-demo"), "the demo reset is gone");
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
        assertEquals(1, saved.getValue().displayScreenIndex());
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

    @Test
    void theTestPrintButtonSendsAPageAndReportsTheResult() throws Exception {
        PrintService printService = mock(PrintService.class);
        SettingsView view = open(new Strings(Locale.ENGLISH), mockService(), printService);

        onFx(() -> ((Button) view.lookup("#test-print")).fire());

        verify(printService, timeout(2000)).testPrint();
        awaitStatus(view, "Test print sent to the printer.");
    }

    @Test
    void aFailedTestPrintShowsAShortReason() throws Exception {
        PrintService printService = mock(PrintService.class);
        org.mockito.Mockito.doThrow(new PrinterException("offline"))
                .when(printService).testPrint();
        SettingsView view = open(new Strings(Locale.ENGLISH), mockService(), printService);

        onFx(() -> ((Button) view.lookup("#test-print")).fire());

        awaitStatus(view, "The test print failed. Check the printer.");
    }

    @Test
    void theTestAnnouncementPlaysAndReportsTheResult() throws Exception {
        AnnouncementService announcements = mock(AnnouncementService.class);
        SettingsView view = open(new Strings(Locale.ENGLISH), mockService(),
                mock(PrintService.class), announcements, mock(BackupService.class), () -> { });

        onFx(() -> ((Button) view.lookup("#test-announce")).fire());

        verify(announcements, timeout(2000)).testAnnouncement();
        awaitStatus(view, "Test announcement played.");
    }

    @Test
    void aFailedTestAnnouncementShowsAShortReason() throws Exception {
        AnnouncementService announcements = mock(AnnouncementService.class);
        org.mockito.Mockito.doThrow(new AudioException("no speaker"))
                .when(announcements).testAnnouncement();
        SettingsView view = open(new Strings(Locale.ENGLISH), mockService(),
                mock(PrintService.class), announcements, mock(BackupService.class), () -> { });

        onFx(() -> ((Button) view.lookup("#test-announce")).fire());

        awaitStatus(view, "The announcement failed. Check the speaker.");
    }

    @Test
    void theTestDisplayOpensTheBoard() throws Exception {
        AtomicBoolean opened = new AtomicBoolean();
        SettingsView view = open(new Strings(Locale.ENGLISH), mockService(),
                mock(PrintService.class), mock(AnnouncementService.class),
                mock(BackupService.class), () -> opened.set(true));

        onFx(() -> ((Button) view.lookup("#test-display")).fire());

        assertTrue(opened.get(), "the board was opened");
        onFx(() -> assertEquals("The customer board is on screen.",
                ((Label) view.lookup("#settings-status")).getText()));
    }

    @Test
    void backupNowWritesASnapshotAndNamesTheFile() throws Exception {
        BackupService backups = mock(BackupService.class);
        Path file = Path.of("D:/backups/tiffinly-manual-20261210-220000.db");
        when(backups.backupNow()).thenReturn(file);
        SettingsView view = open(new Strings(Locale.ENGLISH), mockService(),
                mock(PrintService.class), mock(AnnouncementService.class), backups, () -> { });

        onFx(() -> ((Button) view.lookup("#backup-now")).fire());

        verify(backups, timeout(2000)).backupNow();
        awaitStatus(view, "Backup saved to " + file);
    }

    @Test
    void aFailedBackupShowsTheFolderReason() throws Exception {
        BackupService backups = mock(BackupService.class);
        when(backups.backupNow()).thenThrow(
                new BackupException(BackupException.Reason.DIR_UNAVAILABLE, "no folder"));
        SettingsView view = open(new Strings(Locale.ENGLISH), mockService(),
                mock(PrintService.class), mock(AnnouncementService.class), backups, () -> { });

        onFx(() -> ((Button) view.lookup("#backup-now")).fire());

        awaitStatus(view, "The backup folder cannot be used. Check the path.");
    }

    @Test
    void storedPrintFailuresAppearWithTheirReason() throws Exception {
        PrintService printService = mock(PrintService.class);
        when(printService.failedOrderCount()).thenReturn(2);
        when(printService.lastFailureReason()).thenReturn("printer offline");
        SettingsView view = open(new Strings(Locale.ENGLISH), mockService(), printService);

        awaitLabel(view, "#printer-failures",
                "Printing failed for 2 order(s). Last error: printer offline");
    }

    @Test
    @SuppressWarnings("unchecked")
    void aMissingBoardScreenStaysVisibleAndWarns() throws Exception {
        if (javafx.stage.Screen.getScreens().size() > 5) {
            return; // a machine with six screens cannot show the missing case
        }
        SettingsService settings = mockService();
        SettingsSnapshot current = SNAPSHOT;
        when(settings.current()).thenReturn(new SettingsSnapshot(
                current.businessName(), current.businessDayCutoff(), current.receiptMode(),
                current.receiptFooter(), current.defaultPaymentMode(), current.printAuto(),
                current.announceAuto(), current.displayMaxTokens(), 5,
                current.backupDir(), current.backupKeep()));

        SettingsView view = open(new Strings(Locale.ENGLISH), settings);

        onFx(() -> {
            ChoiceBox<Integer> box = (ChoiceBox<Integer>) view.lookup("#board-screen");
            assertEquals(5, box.getValue(), "the stored screen is still selected");
            var converter = (javafx.util.StringConverter<Integer>) box.getConverter();
            assertEquals("Screen 6 \u00B7 not connected", converter.toString(5));
            Label warning = (Label) view.lookup("#display-warning");
            assertTrue(warning.isVisible(), "the missing-screen warning is shown");
        });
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

    private SettingsView open(Strings strings, SettingsService settings,
                              PrintService printService) throws Exception {
        return open(strings, settings, printService, mock(AnnouncementService.class),
                mock(BackupService.class), () -> { });
    }

    private SettingsView open(Strings strings, SettingsService settings,
                              PrintService printService, AnnouncementService announcements,
                              BackupService backups, Runnable openBoard) throws Exception {
        SettingsView[] holder = new SettingsView[1];
        onFx(() -> {
            SettingsView view = new SettingsView(strings, settings, printService, announcements,
                    backups, openBoard);
            Scene scene = new Scene(view, 1024, 700);
            scene.getStylesheets().add(
                    SettingsViewTest.class.getResource("/ui/app.css").toExternalForm());
            view.applyCss();
            view.layout();
            holder[0] = view;
        });
        return holder[0];
    }

    private static void awaitStatus(SettingsView view, String expected) throws Exception {
        awaitLabel(view, "#settings-status", expected);
    }

    private static void awaitLabel(SettingsView view, String id, String expected)
            throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (System.nanoTime() < deadline) {
            String[] text = new String[1];
            onFx(() -> text[0] = ((Label) view.lookup(id)).getText());
            if (expected.equals(text[0])) {
                return;
            }
            Thread.sleep(25);
        }
        org.junit.jupiter.api.Assertions.fail("label " + id + " never became: " + expected);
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
