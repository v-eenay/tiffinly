package com.progyan.tiffinly;

import com.progyan.tiffinly.backup.BackupFiles;
import com.progyan.tiffinly.backup.BackupService;
import com.progyan.tiffinly.backup.CorruptDatabaseException;
import com.progyan.tiffinly.backup.DatabaseCheck;
import com.progyan.tiffinly.backup.StartupRecovery;
import com.progyan.tiffinly.cash.CashService;
import com.progyan.tiffinly.common.config.AppSettings;
import com.progyan.tiffinly.common.config.InstanceAlreadyRunningException;
import com.progyan.tiffinly.common.config.InstanceLock;
import com.progyan.tiffinly.hardware.audio.AnnouncementService;
import com.progyan.tiffinly.hardware.printer.PrintService;
import com.progyan.tiffinly.menu.MenuService;
import com.progyan.tiffinly.orders.OrderService;
import com.progyan.tiffinly.payments.PaymentService;
import com.progyan.tiffinly.reports.ReportService;
import com.progyan.tiffinly.settings.SettingsService;
import com.progyan.tiffinly.ui.component.BrandMark;
import com.progyan.tiffinly.ui.component.Dialogs;
import com.progyan.tiffinly.ui.component.RestoreChoice;
import com.progyan.tiffinly.ui.OrderStatusUpdates;
import com.progyan.tiffinly.ui.board.CustomerBoardState;
import com.progyan.tiffinly.ui.i18n.Strings;
import com.progyan.tiffinly.ui.motion.Motion;
import com.progyan.tiffinly.ui.shell.Shell;
import com.progyan.tiffinly.ui.style.Fonts;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.geometry.Rectangle2D;
import javafx.scene.Scene;
import javafx.scene.control.Alert;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.stage.Screen;
import javafx.stage.Stage;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.env.Environment;

import java.net.URL;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Single entry point of the desktop application.
 *
 * <p>One JVM hosts both the JavaFX toolkit and the Spring application context.
 * {@link #init()} boots Spring, {@link #start(Stage)} creates the initial
 * window, and {@link #stop()} closes the context. Feature work is added as
 * modules behind the package boundaries described in {@code wiki/architecture.md}.
 */
@SpringBootApplication
@ConfigurationPropertiesScan
public class TiffinlyApplication extends Application {

    private static final Logger LOG = LoggerFactory.getLogger(TiffinlyApplication.class);

    private ConfigurableApplicationContext context;
    private Path dataDir;
    private InstanceLock instanceLock;
    private InstanceAlreadyRunningException alreadyRunning;
    private CorruptDatabaseException damaged;
    private PrintService printService;
    private AnnouncementService announcementService;
    private ExecutorService languageSaver;
    private ExecutorService startupBackup;

    public static void main(String[] args) {
        launch(args);
    }

    @Override
    public void init() {
        String[] args = getParameters().getRaw().toArray(new String[0]);
        try {
            context = new SpringApplicationBuilder(TiffinlyApplication.class)
                    .headless(false)
                    .initializers(this::prepareDataDirectory)
                    .run(args);
        } catch (RuntimeException failure) {
            alreadyRunning = causeOf(failure, InstanceAlreadyRunningException.class);
            if (alreadyRunning != null) {
                // Do not boot: the other copy owns the database, the spool and the devices.
                LOG.warn("Tiffinly is already open on {}", alreadyRunning.lockFile());
                return;
            }
            damaged = causeOf(failure, CorruptDatabaseException.class);
            if (damaged != null) {
                // No bean touched the damaged file, so no misleading backup was written.
                LOG.error("The database is damaged: {}", damaged.detail());
                return;
            }
            throw failure;
        }
    }

    /**
     * Before any bean opens the database: take the single-instance lock, install a
     * staged restore, then prove the live file passes the full integrity check.
     */
    private void prepareDataDirectory(ConfigurableApplicationContext context) {
        Environment environment = context.getEnvironment();
        AppSettings settings = new AppSettings(
                environment.getProperty("tiffinly.data-dir"),
                environment.getProperty("tiffinly.db-file"),
                environment.getProperty("tiffinly.pool-size", Integer.class, 0));
        dataDir = settings.resolvedDataDir();
        instanceLock = InstanceLock.acquire(dataDir);
        BackupFiles.applyPendingRestore(dataDir, settings.databaseFile());
        DatabaseCheck.requireHealthy(settings.databaseFile());
    }

    private static <T extends Throwable> T causeOf(Throwable failure, Class<T> type) {
        for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
            if (type.isInstance(cause)) {
                return type.cast(cause);
            }
        }
        return null;
    }

    @Override
    public void start(Stage primaryStage) {
        if (alreadyRunning != null) {
            Dialogs.alert(Alert.AlertType.WARNING, null,
                            "Tiffinly is already open",
                            "Close the other Tiffinly window, then open this one again.")
                    .showAndWait();
            Platform.exit();
            return;
        }
        if (damaged != null) {
            recoverFromCorruption();
            return;
        }
        SettingsService settingsService = context.getBean(SettingsService.class);
        Motion.setReduced(settingsService.reduceMotion());
        Strings strings = new Strings(Locale.forLanguageTag(settingsService.language()));
        printService = context.getBean(PrintService.class);
        announcementService = context.getBean(AnnouncementService.class);
        Shell shell = new Shell(strings,
                context.getBean(MenuService.class),
                context.getBean(CashService.class),
                context.getBean(OrderService.class),
                context.getBean(PaymentService.class),
                context.getBean(ReportService.class),
                printService,
                announcementService,
                context.getBean(CustomerBoardState.class),
                context.getBean(OrderStatusUpdates.class),
                context.getBean(BackupService.class),
                settingsService);

        Fonts.load();
        // Keep the first window inside the screen. At 150% scaling on a 1080p
        // display the normal 700px height plus the title bar does not fit.
        Rectangle2D visual = Screen.getPrimary().getVisualBounds();
        double width = Math.max(900, Math.min(1024, visual.getWidth() - 32));
        double height = Math.max(600, Math.min(700, visual.getHeight() - 48));
        Scene scene = new Scene(shell.node(), width, height);
        URL stylesheet = TiffinlyApplication.class.getResource("/ui/app.css");
        if (stylesheet != null) {
            scene.getStylesheets().add(stylesheet.toExternalForm());
        }
        shell.installShortcuts(scene);

        shell.setTitleListener(screen -> primaryStage.setTitle(screen + " · Tiffinly"));
        primaryStage.getIcons().add(BrandMark.icon(64));
        primaryStage.setMinWidth(900);
        primaryStage.setMinHeight(600);
        primaryStage.setScene(scene);
        primaryStage.show();

        // The rail switch and Settings both change the language; store whichever is
        // picked without blocking the FX thread.
        languageSaver = Executors.newSingleThreadExecutor(runnable -> {
            Thread thread = new Thread(runnable, "language-saver");
            thread.setDaemon(true);
            return thread;
        });
        strings.localeProperty().addListener((observable, previous, current) ->
                languageSaver.submit(() -> settingsService.saveLanguage(current.getLanguage())));

        // Recover interrupted jobs and start the one printer worker; the speaker gets
        // its own worker. Neither runs in tests unless a test asks for it.
        printService.start();
        announcementService.start();

        // One automatic snapshot per start, off both the FX thread and the UI's path.
        startupBackup = Executors.newSingleThreadExecutor(runnable -> {
            Thread thread = new Thread(runnable, "startup-backup");
            thread.setDaemon(true);
            return thread;
        });
        startupBackup.submit(() -> {
            try {
                context.getBean(BackupService.class).automaticBackup();
            } catch (RuntimeException failure) {
                LOG.warn("The startup backup failed", failure);
            }
        });
    }

    /**
     * A damaged database stops normal startup. Offer the backups that pass the full
     * check, stage one, then exit; the next start installs it and keeps the damaged file.
     */
    private void recoverFromCorruption() {
        Path folder = StartupRecovery.backupsFolder(dataDir);
        List<Path> backups = StartupRecovery.restorableBackups(dataDir);
        Alert alert = Dialogs.alert(Alert.AlertType.ERROR, null,
                "Tiffinly cannot open its data",
                "The saved data file is damaged. Tiffinly stopped before it changed anything.");
        alert.setContentText(backups.isEmpty()
                ? "Tiffinly found no backup it can use in this folder:\n" + folder + "\n"
                        + "Copy a backup file into that folder, then open Tiffinly again."
                : "You can start again from a backup. Tiffinly keeps your damaged file.");
        ButtonType restore = new ButtonType("Restore a backup\u2026", ButtonBar.ButtonData.OK_DONE);
        ButtonType close = new ButtonType("Close", ButtonBar.ButtonData.CANCEL_CLOSE);
        if (backups.isEmpty()) {
            alert.getButtonTypes().setAll(close);
        } else {
            alert.getButtonTypes().setAll(restore, close);
            Dialogs.styleButton(alert.getDialogPane(), restore, "action-danger");
        }
        // Always show the alert: with no backup, the list is empty and the operator
        // still has to see why. A short-circuit here used to skip the dialog.
        Optional<ButtonType> answer = alert.showAndWait();
        boolean wantsRestore = !backups.isEmpty()
                && answer.filter(button -> button == restore).isPresent();
        if (wantsRestore) {
            Optional<Path> chosen = RestoreChoice.choose(backups);
            chosen.ifPresent(this::stageRecovery);
        }
        Platform.exit();
    }

    private void stageRecovery(Path candidate) {
        try {
            StartupRecovery.stage(dataDir, candidate);
            Dialogs.alert(Alert.AlertType.INFORMATION, null,
                            "Restore is ready",
                            "Tiffinly will close now. Open Tiffinly again to finish the restore.")
                    .showAndWait();
        } catch (RuntimeException failure) {
            LOG.error("Could not stage the restore", failure);
            Dialogs.alert(Alert.AlertType.ERROR, null,
                            "Tiffinly could not copy the backup",
                            "Close Tiffinly, then choose another backup.")
                    .showAndWait();
        }
    }

    @Override
    public void stop() {
        if (announcementService != null) {
            announcementService.stop();
        }
        if (printService != null) {
            printService.stop();
        }
        if (languageSaver != null) {
            languageSaver.shutdownNow();
        }
        if (startupBackup != null) {
            startupBackup.shutdownNow();
        }
        if (context != null) {
            context.close();
        }
        if (instanceLock != null) {
            instanceLock.close();
        }
    }

    /** Exposed for tests and tooling that want to boot the context without a window. */
    static ConfigurableApplicationContext runContext(String[] args) {
        return SpringApplication.run(TiffinlyApplication.class, args);
    }
}
