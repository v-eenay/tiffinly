# Tests and implementation sequence

Source: specification sections 14-15. Every feature ships with automated tests for its rules; each build step is complete only after tests pass and its end-to-end exit criterion works. The skeleton, the menu feature and cash sessions exist (Spring/JavaFX lifecycle, SQLite configuration, Flyway `V001`-`V002`, menu service/repository and screen, cash open/close with expected cash and the audit writer); POS reads the sellable catalog from the menu service. The frontend is being completed before the backend resumes, with Orders, Kitchen, Reports and the customer board running on a shared demo store; see [frontend plan](frontend-plan.md). Orders, payments, reports, hardware and backup are not implemented yet.

## Test harness

- Latest stable compatible JUnit and AssertJ; repository/service integration tests use a fresh temporary **file-backed** SQLite database, real migrations, real configured pooled connections and transaction manager. This supersedes the specification's JUnit 5 version choice. An in-memory DB is not a substitute for WAL, restart, multiple connections or file recovery tests.
- Seed a known business, branch and actor, then create deterministic fixtures. Inject clock, local zone, ID generator and fake hardware. Isolate each test's database and directories. Use parallel threads/connections and barriers for actual concurrency, not sequential simulations.
- Use ArchUnit to enforce the package/interface boundaries. TestFX is for targeted UI smoke tests rather than all business rules, subject to a compatibility spike with the selected latest stable stack. Fake printer/audio gateways must be able to fail deterministically; printer formatter/encoder tests run without a device.
- Record selected Java, driver and embedded SQLite versions, target OS and machine when benchmarking. Assertions should compare integer paisa and persisted ledger rows, not formatted decimal strings alone.

## Automated coverage matrix

| Area | Cases and assertions |
| --- | --- |
| Database bootstrap | Apply `V001` to empty DB; seed exactly one business/branch/user. Validate each new pool connection has FK, WAL, synchronous and timeout settings. FK and CHECK violations fail. Reopen the file and verify migrations/seed are not duplicated. Verify embedded SQLite includes the WAL fix. |
| Business date | Midnight and non-midnight cutoffs, just before/at/after boundary, previous month/year, local-zone transitions where applicable; historical order date stays fixed after settings change. |
| Tokens | Parallel committed orders for same branch/date yield unique consecutive values; separate days reset to 1, distinct branches are isolated, restart continues sequence, padding above 999/99999 does not truncate. Cancelling never reuses a token. |
| Rollback | Inject failure after token allocation, after order insert, after payment, and after print job; verify no partial rows, no emitted after-commit hardware work and token allocation is rolled back. |
| Menu and prices | Empty order, missing/archived/unavailable item and nonpositive quantity rejected. Editing name/price or archiving a menu item does not change saved order snapshots or totals. Cache invalidates on menu write. |
| Money | Large integer values, zero and overflow boundaries, multiple line sums, exact formatting, no floating-point drift. Zero-order payment behavior remains blocked pending decision. |
| Status machine | Parameterize all source/target pairs including terminal/self transitions; only listed pairs succeed. Stale guarded update affects zero rows and produces no history. Required cancellation reason, initial history, actor/time, unpaid completion confirmation and audit. |
| Ledger | Full payment only; payment method/reference/session recorded. Test pay -> refund -> re-pay, independent status, cancelled paid prompt without implicit refund, method/amount/reason preservation, payment-status cache vs ledger after every operation. Test cancelled-order payment according to the resolved conflict between sections 5.6 and 7.3. Concurrent duplicate pay/refund must not create invalid ledger rows. |
| Cash sessions | Unique open session under races, open float/count validations, mixed cash/digital methods, refunds in a later session, exact signed difference, immutable closed session, active-order close warning without prohibition. Test concurrent close/payment so no entry is silently attached to a closed session. |
| Hardware isolation | Throwing printer/audio leaves committed orders intact; printer job failure is visible. Ensure hardware executes after commit, not on FX thread; rollback emits no usable device event. Test FIFO, bounded audio drop-oldest, repeat, retry count after decision, reprint as a new row. |
| Recovery | Kill/reopen around print job states; pending and printing requeue, failed does not auto-requeue; READY board rebuilt and removal/re-entry behavior works. Account for possible duplicate physical print after crash. |
| Backup/restore | Back up live WAL DB with ongoing writes; compare restored dataset to the captured backup snapshot, not an independently changing live DB. Test integrity/schema failure, filename collision, interrupted backup/restore, safety copy, old/new schema, unwritable target and retention without deleting manual/unrelated files. |
| Reports | Known fixture includes same order paid/refunded/repaid, different dates/sessions/methods, cancelled paid, multiple items and multiple ledger rows. Assert sums, grouping, zero rows, branch isolation, CSV escaping and no join multiplication. Date policy tests follow resolution. |
| Architecture | No `ui` dependencies from domain, controllers do not access repositories, cross-module access via services, no domain dependency on hardware implementations, report queries read-only by design. |
| UI smoke | POS save with selected payment mode; missing session dialog; invalid operations and failed save keep cart; keyboard navigation; printing warning; no FX thread blocking. Include focus-dependent shortcut behavior once decided. |

## Target-machine tests

Manually simulate 300 orders in 30 minutes with bursts; unplug printer during rush; disconnect the second monitor; kill the process with Task Manager at transaction/print boundaries; sleep and wake the laptop. Verify no partial order/ledger, no missing committed order after process kill, and correct recovery. Separately test power-loss expectations against the selected SQLite durability policy; a process kill is not a power-loss test. Exercise real print alignment, Nepali/English characters if required, paper width, speaker, offline behavior and installer.

Performance targets: order save below 200 ms at the 95th percentile, menu screen load below 300 ms, UI never frozen during printing or announcing. State whether save measurement includes UI dispatch and commit; record dataset size, hardware, runtime and durability configuration. Device printing is asynchronous and must not be added to order-save latency.

Re-run the save-latency measurement on the target computer with `./mvnw -B -ntp test -Dtest=SaveLatencyBenchmarkTest -Dtiffinly.benchmark=true`. The ordinary test run skips it. The report is printed and written to `target/benchmark/save-latency.txt`; it records the durability setting, the hardware and p50/p95/p99. The test reports the 200 ms target and never fails on a slow computer.

Also run the [clean-machine installer gate](technology-and-distribution.md#release-gate) on every supported OS/CPU, with networking disconnected and no preinstalled application runtime, and the [scalability capacity checks](scalability.md#capacity-verification) with accumulated history and representative load. These are requirements to verify when an app exists, not completed tests.

## Build sequence and exit gates

1. **Skeleton:** Maven single module; JavaFX/Spring lifecycle; data directory; SQLite configuration and fixed engine; Flyway initial schema/seed; logging and ArchUnit. Verify startup, connection pragmas, migrations and durability decision.
2. **Menu:** repositories, services, screen; create/edit categories and items, ordering, availability and archive; snapshots and cache tests as features arrive.
3. **Cash sessions:** open/close, summary, one-open constraint, expected cash; exit with correct close calculations. Ledger-dependent calculations can be fully verified as step 5 lands.
4. **Orders/tokens:** transactional create, counter, initial history, state transitions and search. Exit with concurrency, rollback, restart and transition tests. Preserve the step-5 dependency of checkout payment without pretending that immediate-payment support already exists.
5. **Payments/refunds:** full ledger, pay/refund/re-pay, cancellation prompt, cached state and session attribution; exit with ledger/concurrency and cash tests. Resolve zero-total/refund-session issues first.
6. **POS/Orders/Kitchen:** complete keyboard-first workflow without physical hardware, including explicit confirmations and async state.
7. **Reports:** all defined reports and CSV; use known fixtures and settle date semantics first.
8. **Hardware:** gateway/formatter/queue/reprint, audio and ready display. Exit with failure-isolation tests and real target hardware verified; confirm model, OS, language and layout.
9. **Backup/restore, settings and startup checks:** verify live snapshot, corruption/recovery, retention and restore safety. Introduce startup checks earlier if needed to avoid running incomplete recovery paths; this is sequencing guidance, not a feature omission.
10. **Hardening:** rush, crash, sleep, unplug and target-machine installer tests; meet performance targets and install on canteen PC.

The source build order has dependencies across steps: initial schema includes print jobs before hardware is built, immediate checkout payment depends on step 5, and the settings defaults can be read in code before the settings screen exists. Use controlled intermediate stubs/interfaces where necessary and do not claim a later-stage feature is complete early.

**Frontend-first sequencing (decided 2026-12-08).** The whole frontend is finished before backend work resumes: shell restyle, shared demo store, all seven screens and the customer ready board, with Settings persisting its real keys and the Menu, POS catalog and Cash screens backed by services. Orders, Kitchen and Reports run on demo state; the board is display-only. The demo store never writes to the business database and is deleted when the real services land. This moves no business rule earlier: step 6 still owns working POS/Orders/Kitchen behavior, a demo-backed screen is not a completed step, and every backend step's exit gate is unchanged. See [frontend plan](frontend-plan.md).