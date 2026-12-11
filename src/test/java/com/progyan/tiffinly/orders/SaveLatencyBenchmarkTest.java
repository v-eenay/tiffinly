package com.progyan.tiffinly.orders;

import com.progyan.tiffinly.cash.CashService;
import com.progyan.tiffinly.menu.MenuService;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * Measures the time to save one order on the selected durability setting.
 *
 * <p>It measures; it does not judge. The 200 ms target is only reported, so the test
 * never fails on a slower computer. It is off by default because the ordinary test
 * run must stay fast and must not depend on the machine.
 *
 * <p>To measure on the canteen computer, run this from the project folder:
 *
 * <pre>
 * ./mvnw -B -ntp test -Dtest=SaveLatencyBenchmarkTest -Dtiffinly.benchmark=true
 * </pre>
 *
 * <p>The report is printed and also written to {@code target/benchmark/save-latency.txt}.
 * Send that file back, because it records the hardware, the durability setting and the
 * latency percentiles.
 */
@SpringBootTest
@EnabledIfSystemProperty(named = "tiffinly.benchmark", matches = "true")
class SaveLatencyBenchmarkTest {

    private static final int WARMUP_RUNS = 30;
    private static final int MEASURED_RUNS = 300;
    private static final long TARGET_P95_MILLIS = 200;

    private static final Path DATA_DIR = tempDirectory();

    @DynamicPropertySource
    static void dataDirectory(DynamicPropertyRegistry registry) {
        registry.add("tiffinly.data-dir", DATA_DIR::toString);
    }

    @Autowired
    OrderService orders;

    @Autowired
    MenuService menu;

    @Autowired
    CashService cash;

    @Autowired
    JdbcTemplate jdbc;

    @Test
    void measureSaveLatency() {
        String snacks = menu.createCategory("Snacks");
        String momo = menu.createItem(snacks, "Momo", 8000);
        String tea = menu.createItem(snacks, "Tea", 3000);
        cash.open(10000);

        String journalMode = jdbc.queryForObject("PRAGMA journal_mode", String.class);
        int synchronous = jdbc.queryForObject("PRAGMA synchronous", Integer.class);

        for (int run = 0; run < WARMUP_RUNS; run++) {
            save(momo, tea);
        }

        long[] millis = new long[MEASURED_RUNS];
        for (int run = 0; run < MEASURED_RUNS; run++) {
            long start = System.nanoTime();
            save(momo, tea);
            millis[run] = (System.nanoTime() - start) / 1_000_000L;
        }
        Arrays.sort(millis);

        long total = 0;
        for (long value : millis) {
            total += value;
        }
        long mean = total / MEASURED_RUNS;
        long p50 = percentile(millis, 50);
        long p95 = percentile(millis, 95);
        long p99 = percentile(millis, 99);
        long max = millis[MEASURED_RUNS - 1];

        String report = """
                journal=%s synchronous=%d
                runs=%d warmup=%d
                mean=%d ms p50=%d ms p95=%d ms p99=%d ms max=%d ms total=%d ms
                target=200 ms p95WithinTarget=%s
                os=%s %s java=%s cpus=%d
                """.formatted(
                journalMode, synchronous,
                MEASURED_RUNS, WARMUP_RUNS,
                mean, p50, p95, p99, max, total,
                p95 <= TARGET_P95_MILLIS,
                System.getProperty("os.name"), System.getProperty("os.version"),
                System.getProperty("java.version"), Runtime.getRuntime().availableProcessors());

        System.out.println(report);
        writeReport(report);
    }

    private void save(String firstItemId, String secondItemId) {
        orders.createOrder(new OrderCommand(
                List.of(new OrderLineRequest(firstItemId, 2), new OrderLineRequest(secondItemId, 1)),
                null));
    }

    /** Nearest-rank percentile of a sorted array: the value at or below this share. */
    private static long percentile(long[] sorted, int percent) {
        int rank = (int) Math.ceil(percent / 100.0 * sorted.length);
        return sorted[Math.max(0, rank - 1)];
    }

    private static void writeReport(String report) {
        Path folder = Path.of("target", "benchmark");
        try {
            Files.createDirectories(folder);
            Files.writeString(folder.resolve("save-latency.txt"), report);
        } catch (IOException failure) {
            throw new IllegalStateException("Cannot write the benchmark report", failure);
        }
    }

    private static Path tempDirectory() {
        try {
            return Files.createDirectories(
                    Path.of("target", "benchmark-db", UUID.randomUUID().toString()));
        } catch (IOException failure) {
            throw new IllegalStateException(failure);
        }
    }
}
