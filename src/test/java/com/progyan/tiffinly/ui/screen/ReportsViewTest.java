package com.progyan.tiffinly.ui.screen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import com.progyan.tiffinly.reports.ReportFixtures;
import com.progyan.tiffinly.reports.ReportService;
import com.progyan.tiffinly.reports.SalesReport;
import com.progyan.tiffinly.ui.i18n.Strings;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;
import javafx.application.Platform;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Label;
import javafx.scene.control.TableView;
import javafx.scene.control.ToggleButton;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * Reports view over a stub service: the loaded figures, the range each preset asks
 * for, the empty state and the short error line.
 */
class ReportsViewTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 8);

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
    void todayShowsTheLoadedFigures() throws Exception {
        ReportsView view = open((from, to) -> ReportFixtures.sample(from, to));

        waitFor(() -> kpi(view).size() == 4 && !kpi(view).getFirst().isEmpty());
        onFx(() -> {
            assertEquals(List.of("Rs 350.00", "Rs 50.00", "Rs 300.00", "7"),
                    kpi(view), "gross, refunds, net and order count");
            assertEquals(4, tableRows(view, ".payment-table"), "every method gets a row");
            assertEquals(3, tableRows(view, ".items-table"));
            assertEquals(1, tableRows(view, ".cancelled-table"));
            assertEquals(1, tableRows(view, ".refunds-table"));
            assertEquals(5, view.lookupAll(".report-count").size());
            assertEquals("\u00B7 7", view.lookupAll(".mono").stream()
                    .map(node -> ((Label) node).getText())
                    .filter(text -> text.startsWith("\u00B7"))
                    .findFirst().orElseThrow(), "units sold in the range");
            assertTrue(!export(view).isDisabled(), "Export is ready once the report is shown");
        });
    }

    @Test
    void theWeekPresetAsksForSevenDays() throws Exception {
        AtomicReference<LocalDate> from = new AtomicReference<>();
        AtomicReference<LocalDate> to = new AtomicReference<>();
        ReportsView view = open((start, end) -> {
            from.set(start);
            to.set(end);
            return ReportFixtures.sample(start, end);
        });

        onFx(() -> filter(view, 1).fire());

        waitFor(() -> TODAY.minusDays(6).equals(from.get()) && TODAY.equals(to.get()));
    }

    @Test
    void aCustomRangeAsksForThePickedDates() throws Exception {
        AtomicReference<LocalDate> from = new AtomicReference<>();
        AtomicReference<LocalDate> to = new AtomicReference<>();
        ReportsView view = open((start, end) -> {
            from.set(start);
            to.set(end);
            return ReportFixtures.sample(start, end);
        });

        onFx(() -> {
            filter(view, 3).fire();
            List<DatePicker> pickers = view.lookupAll(".date-picker").stream()
                    .map(DatePicker.class::cast)
                    .toList();
            pickers.get(0).setValue(LocalDate.of(2026, 11, 1));
            pickers.get(1).setValue(LocalDate.of(2026, 11, 30));
        });

        waitFor(() -> LocalDate.of(2026, 11, 1).equals(from.get())
                && LocalDate.of(2026, 11, 30).equals(to.get()));
    }

    @Test
    void anEmptyRangeShowsZerosAndTheEmptyState() throws Exception {
        ReportsView view = open((from, to) -> ReportFixtures.empty(from, to));

        waitFor(() -> !kpi(view).isEmpty() && kpi(view).getFirst().equals("Rs 0.00"));
        onFx(() -> {
            assertEquals(List.of("Rs 0.00", "Rs 0.00", "Rs 0.00", "0"), kpi(view));
            assertTrue(view.lookupAll(".empty-title").stream()
                    .map(node -> ((Label) node).getText())
                    .anyMatch("No orders in this range"::equals));
        });
    }

    @Test
    void aFailedReadShowsTheShortError() throws Exception {
        ReportsView view = open((from, to) -> {
            throw new IllegalStateException("database is locked");
        });

        waitFor(() -> view.lookupAll(".error-text").stream()
                .map(node -> ((Label) node).getText())
                .anyMatch("Could not load the report. Try again."::equals));
        onFx(() -> {
            assertTrue(export(view).isDisabled(), "a failed read cannot export stale data");
            assertTrue(kpi(view).stream().allMatch(String::isEmpty), "no stale figures");
        });
    }

    @Test
    void onShownReadsTheRangeAgainAndKeepsTheFigures() throws Exception {
        java.util.concurrent.atomic.AtomicInteger reads =
                new java.util.concurrent.atomic.AtomicInteger();
        ReportsView view = open((from, to) -> {
            reads.incrementAndGet();
            return ReportFixtures.sample(from, to);
        });
        waitFor(() -> reads.get() == 1);

        onFx(view::onShown);

        waitFor(() -> reads.get() == 2);
        onFx(() -> assertTrue(kpi(view).stream().allMatch(text -> !text.isEmpty()),
                "a sale made on another screen shows without a blank frame"));
    }

    // --- helpers --------------------------------------------------------------

    private ReportsView open(ReportService service) throws Exception {
        ReportsView[] holder = new ReportsView[1];
        onFx(() -> {
            ReportsView view = new ReportsView(new Strings(Locale.ENGLISH), service,
                    () -> TODAY);
            Scene scene = new Scene(view, 1024, 700);
            scene.getStylesheets().add(
                    ReportsViewTest.class.getResource("/ui/app.css").toExternalForm());
            view.applyCss();
            view.layout();
            holder[0] = view;
        });
        return holder[0];
    }

    private static List<String> kpi(ReportsView view) {
        return view.lookupAll(".kpi-value").stream()
                .map(node -> ((Label) node).getText())
                .toList();
    }

    private static ToggleButton filter(ReportsView view, int index) {
        return (ToggleButton) view.lookupAll(".filter-button").toArray()[index];
    }

    private static Button export(ReportsView view) {
        return view.lookupAll(".button").stream()
                .filter(node -> node instanceof Button button
                        && "Export CSV".equals(button.getText()))
                .map(Button.class::cast)
                .findFirst()
                .orElseThrow(() -> new AssertionError("no Export CSV button"));
    }

    private static int tableRows(ReportsView view, String selector) {
        TableView<?> table = (TableView<?>) view.lookup(selector);
        return Objects.requireNonNull(table, "no table " + selector).getItems().size();
    }

    private static void waitFor(BooleanSupplier condition) throws Exception {
        long deadline = System.currentTimeMillis() + 10_000;
        while (System.currentTimeMillis() < deadline) {
            if (Boolean.TRUE.equals(onFxValue(condition::getAsBoolean))) {
                return;
            }
            Thread.sleep(25);
        }
        fail("the view did not reach the expected state");
    }

    private static void onFx(ThrowingRunnable action) throws Exception {
        onFxValue(() -> {
            action.run();
            return null;
        });
    }

    private static <T> T onFxValue(ThrowingSupplier<T> action) throws Exception {
        CountDownLatch done = new CountDownLatch(1);
        Throwable[] failure = new Throwable[1];
        Object[] value = new Object[1];
        Platform.runLater(() -> {
            try {
                value[0] = action.get();
            } catch (Throwable throwable) {
                failure[0] = throwable;
            } finally {
                done.countDown();
            }
        });
        assertTrue(done.await(15, TimeUnit.SECONDS));
        if (failure[0] != null) {
            throw new AssertionError(failure[0]);
        }
        @SuppressWarnings("unchecked")
        T result = (T) value[0];
        return result;
    }

    @FunctionalInterface
    private interface ThrowingRunnable {
        void run() throws Exception;
    }

    @FunctionalInterface
    private interface ThrowingSupplier<T> {
        T get() throws Exception;
    }
}
