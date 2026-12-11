package com.progyan.tiffinly;

import com.progyan.tiffinly.backup.BackupService;
import com.progyan.tiffinly.cash.CashService;
import com.progyan.tiffinly.common.config.AppDirectories;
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
import com.progyan.tiffinly.ui.board.ReadyBoardState;
import com.progyan.tiffinly.ui.i18n.Strings;
import com.progyan.tiffinly.ui.motion.Motion;
import com.progyan.tiffinly.ui.shell.Shell;
import com.progyan.tiffinly.ui.style.Fonts;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.geometry.Rectangle2D;
import javafx.scene.Scene;
import javafx.scene.control.Alert;
import javafx.stage.Screen;
import javafx.stage.Stage;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ConfigurableApplicationContext;

import java.net.URL;
import java.util.Locale;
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
    private InstanceLock instanceLock;
    private InstanceAlreadyRunningException alreadyRunning;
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
                    .initializers(this::lockDataDirectory)
                    .run(args);
        } catch (RuntimeException failure) {
            InstanceAlreadyRunningException running = alreadyRunningCause(failure);
            if (running == null) {
                throw failure;
            }
            // Do not boot: the other copy owns the database, the spool and the devices.
            alreadyRunning = running;
            LOG.warn("Tiffinly is already open on {}", running.lockFile());
        }
    }

    /** Takes the single-instance lock before any bean opens the database. */
    private void lockDataDirectory(ConfigurableApplicationContext context) {
        String configured = context.getEnvironment().getProperty("tiffinly.data-dir");
        instanceLock = InstanceLock.acquire(AppDirectories.resolveDataDir(configured));
    }

    private static InstanceAlreadyRunningException alreadyRunningCause(Throwable failure) {
        for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
            if (cause instanceof InstanceAlreadyRunningException running) {
                return running;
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
                context.getBean(ReadyBoardState.class),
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
