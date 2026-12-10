package com.progyan.tiffinly.reports;

import com.progyan.tiffinly.common.AppIdentity;
import java.time.LocalDate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Assembles one report from the separate aggregate queries in one read transaction,
 * so every figure describes the same committed state.
 */
@Service
public class ReportServiceImpl implements ReportService {

    private final JdbcReportQueries queries;
    private final AppIdentity identity;

    ReportServiceImpl(JdbcReportQueries queries, AppIdentity identity) {
        this.queries = queries;
        this.identity = identity;
    }

    @Override
    @Transactional(readOnly = true)
    public SalesReport report(LocalDate from, LocalDate to) {
        if (from == null || to == null) {
            throw new IllegalArgumentException("a report needs both dates");
        }
        if (from.isAfter(to)) {
            throw new IllegalArgumentException("the start date is after the end date");
        }
        String branchId = identity.branchId();
        long gross = queries.gross(branchId, from, to);
        long refunds = queries.refunds(branchId, from, to);
        return new SalesReport(
                from,
                to,
                gross,
                refunds,
                gross - refunds,
                queries.statusTotals(queries.statusCounts(branchId, from, to)),
                queries.methodTotals(
                        queries.paymentCounts(branchId, from, to),
                        queries.grossByMethod(branchId, from, to),
                        queries.refundsByMethod(branchId, from, to)),
                queries.items(branchId, from, to),
                queries.cancelled(branchId, from, to),
                queries.refundLines(branchId, from, to));
    }
}
