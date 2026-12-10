package com.progyan.tiffinly.reports;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

import com.progyan.tiffinly.common.AppIdentity;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

/** CSV shape and quoting; no database is involved. */
class ReportCsvTest {

    private static final LocalDate DAY = LocalDate.of(2026, 12, 8);

    @Test
    void writesEverySectionWithFaithfulValues() {
        String csv = ReportCsv.write(ReportFixtures.sample(DAY, DAY));
        List<String> lines = csv.lines().toList();

        assertThat(lines).containsSubsequence("summary", "from,2026-12-08", "to,2026-12-08",
                "gross_paisa,35000", "refunds_paisa,5000", "net_paisa,30000");
        assertThat(lines).contains("orders_by_status", "status,orders", "CANCELLED,1");
        assertThat(lines).contains("payments",
                "method,payments,gross_paisa,refunds_paisa,net_paisa", "CASH,2,20000,0,20000");
        assertThat(lines).contains("items", "item,quantity,total_paisa", "Masala Tea,2,6000");
        assertThat(lines).contains("cancelled_orders",
                "token,order_no,business_date,total_paisa,payment_status,reason");
        assertThat(lines).contains("refunds", "order_no,method,amount_paisa,reason");
    }

    @Test
    void quotesCommasQuotesAndLineBreaks() {
        assertThat(ReportCsv.escape("Buff, Momo")).isEqualTo("\"Buff, Momo\"");
        assertThat(ReportCsv.escape("say \"hello\"")).isEqualTo("\"say \"\"hello\"\"\"");
        assertThat(ReportCsv.escape("one\ntwo")).isEqualTo("\"one\ntwo\"");
        assertThat(ReportCsv.escape("plain")).isEqualTo("plain");
        assertThat(ReportCsv.escape(null)).isEmpty();
    }

    @Test
    void neutralisesFormulaStartsButKeepsNegativeNumbers() {
        assertThat(ReportCsv.escape("=SUM(A1)")).isEqualTo("'=SUM(A1)");
        assertThat(ReportCsv.escape("+1234")).isEqualTo("'+1234");
        assertThat(ReportCsv.escape("@cmd")).isEqualTo("'@cmd");
        assertThat(ReportCsv.escape("-500")).isEqualTo("-500");
    }

    @Test
    void namesTheFileAfterTheRange() {
        assertThat(ReportCsv.fileName(ReportFixtures.sample(DAY, DAY)))
                .isEqualTo("tiffinly-report-2026-12-08_2026-12-08.csv");
    }

    @Test
    void rejectsAReversedRange() {
        ReportService service = new ReportServiceImpl(
                mock(JdbcReportQueries.class), mock(AppIdentity.class));

        assertThatThrownBy(() -> service.report(DAY, DAY.minusDays(1)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.report(DAY, null))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
