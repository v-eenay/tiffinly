# Scalability and capacity

The user requires a scalable app but has not specified a future number of registers, sites, years of history, or peak load. This page separates the existing single-computer MVP from possible later expansion. It describes design and test goals, not measured capacity or authorization to add multi-user/cloud features now.

## MVP: scale within one computer

The current scope is one JVM, one local SQLite database, one branch and one operator workflow. Support growth in stored order, payment and audit history and short bursts of activity while preserving correctness, offline operation and responsive UI. The source's existing target is 300 orders in 30 minutes with bursts, order-save p95 under 200 ms, menu load under 300 ms, and no UI freeze from printing/audio. Those are acceptance targets on the target machine, not results measured here. No retention period or maximum data size is specified; never silently delete protected financial/history records to maintain speed.

- Keep write transactions short and hardware/file/network work outside them; process UI operations in background. The SQLite WAL permits concurrent readers and one writer per database, not parallel writes. More pool connections do not remove that writer limit.
- Query by branch and bounded date/status ranges; paginate or virtualize large order lists and reports while keeping totals accurate for the **full** requested range. Avoid loading all historical orders into UI memory. Add/adjust indexes based on measured query plans and workload via append-only Flyway migration; indexes improve reads but add write/storage cost.
- Prevent large reports and CSV exports from freezing the UI or holding long-lived read snapshots unnecessarily. For a consistent export during concurrent writes, deliberately choose and test a snapshot strategy; don't trade consistency for short transactions silently. Close cursors and resources; monitor WAL growth and checkpoint starvation.
- Keep transient work bounded and provide clear feedback under backpressure. Persist print jobs before worker processing; do not drop committed print jobs to control memory. Audio's specified bounded queue and drop-oldest behavior are different. Do not queue unbounded repeated user save attempts.
- Monitor data/backup growth, disk space, queue backlog and error rates locally. Space exhaustion must fail the current operation clearly and atomically; backup failure remains a non-blocking warning. Capacity planning includes database, WAL, temporary working space, retained backups and installation files. No mandatory telemetry service or cloud is required.

## Capacity verification

Measure on a representative lowest-supported canteen computer with the **installed** app, selected SQLite durability setting, printer behavior, and realistic item counts. Capture CPU/RAM, storage, OS, versions, history size, database/WAL/backup size and workload; record p50/p95/p99 save latency, UI latency, error counts, busy retries, backup/report time, memory and disk. At minimum:

1. Establish an empty/small-database baseline and run the specified 300 orders/30 minutes with bursts, concurrent report activity and printer offline/recovery. The save target measures completed database commit, not physical print completion.
2. Repeat with representative accumulated data. As an illustrative fixture, 300 orders/day for 365 days is 109,500 orders; three such years is 328,500. These are **test examples**, not a promised capacity or a newly approved retention/volume requirement. Include item rows, paid/unpaid/cancelled orders, refunds, sessions and print/audit history.
3. Test concurrent saves, payment/refund/close, long report/export reads, backup during activity, startup recovery, low disk and WAL checkpoint behavior. Confirm token uniqueness, ledger totals, no partial commits and recoverability as load rises.
4. Review indexed query plans and elapsed time, memory, UI responsiveness and backup space at each dataset size. Record pass/fail against the existing p95/menu targets and any agreed additional reporting/startup limits. Any new threshold, peak rate or supported history horizon needs an explicit decision.

## Future growth beyond this MVP

Multiple simultaneous POS computers, multiple operators, central administration, more branches or shared real-time data are not provided by a single-process SQLite desktop app. Do not place a WAL database on a shared network drive. If those capabilities become requirements, design a separate client/server architecture, potentially with a server database such as PostgreSQL, authenticated/authorized operators, API contracts, centralized deployment and new security/backup procedures. Those are a future project, not current deliverables.

Service boundaries, branch scoping, stable IDs, append-only ledgers and repository interfaces reduce migration work but do **not** make a distributed system automatically safe. The future design must explicitly address cross-client token allocation, duplicate command handling, transaction isolation and concurrency, distributed event delivery, printer ownership, authorization, cash-session ownership, database migrations, data import/reconciliation, and monitoring. Offline multi-device operation would additionally need a separate conflict-resolution/synchronization model; it is not solved by adding REST. Define availability and failure semantics before implementation.

See [SQLite appropriate uses](https://www.sqlite.org/whentouse.html) and [WAL concurrency](https://www.sqlite.org/wal.html) for the documented single-writer and shared-filesystem constraints.