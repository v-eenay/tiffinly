# Frontend completion plan

Written on 2026-12-09, after the accessibility and visual-baseline sprints. This page
records what is real today, what still runs on sample data, and the work that makes
every screen use the real services. The product rules stay in [domain](domain.md),
[ui](ui.md), [reports](reports.md) and [hardware](hardware.md). This page adds no
business rule.

## What is real today

| Area | State | Evidence |
| --- | --- | --- |
| Spring, SQLite, Flyway (`V001`, `V002`), one branch and one operator | Real | `TiffinlyApplication`, `db/migration` |
| Menu: categories, items, ordering, availability, archive, show-archived | Real | `MenuService`, `MenuView` |
| Cash: open, close, expected cash, signed difference, warnings | Real | `CashService`, `CashView` |
| Settings persistence: name, cutoff, receipt mode and footer, default payment, auto-print/announce, token limit, backup folder and keep | Real | `SettingsService`, `SettingsView` |
| Audit trail (cash and settings actions) | Real | `AuditService` |
| Design system, fonts, icons, focus, contrast, 40px targets | Real | `app.css`, `ContrastTest`, `AccessibilityTest` |
| 56 visual baselines: 7 screens, 4 sizes, 2 languages | Real | `VisualBaselineTest` |
| POS catalogue, cart, save and token | Real menu and orders; cart is UI state | `PosView`, `CartModel` |
| POS save, token feedback | Real | `PosView` calls `OrderService` and `PaymentService`; `PosViewTest` |
| Orders: list, filter, search, ready/complete/cancel, pay, refund, reprint, announce | Real | `OrdersView` calls `OrderService`, `PaymentService`, `PrintService`, `AnnouncementService`; `OrdersViewTest`, `OrdersViewServicesTest` |
| Kitchen cards, filters and actions | Real | `KitchenView` calls `OrderService`; `KitchenViewTest` |
| Customer board | Real | `CustomerBoardState` from committed events; `CustomerBoardStateTest` |
| Reports: presets, KPIs, payment table, top items, CSV | Real | `ReportService` and `ReportsView`; `ReportServiceTest` |
| Printer queue, receipt formatter, reprint, test print, failure banner | Real | `hardware.printer`, `PrintQueueTest`, `ReceiptFormatterTest` |
| Announce token | Real queue and wording; OS speech unverified | `hardware.audio`, `AnnouncementServiceTest` |
| Customer display control | Real | `SettingsView` screen choice and `BoardWindow`; real monitor unverified |
| Pay and refund in Orders | Real | `PaymentDialog`, `RefundDialog`, `PaymentService` |
| Test print, test announcement, test display | Real | `SettingsView`; devices unverified |
| Backup now, restore, retention | Real | `backup/BackupService`; `BackupServiceTest` |
| Printer integration | Real (file gateway; device unverified) | `PrinterGateway`, `PrintServiceImpl` |
| Audio integration | Real on Windows (SAPI in a child process); a log file elsewhere | `hardware/audio` |
| Display integration | **Missing** | `hardware/display` has only `package-info` |
| Orders and tokens (create, status machine, daily tokens) | Real | `OrderService`, `TokenService`, `OrderServiceTest` |
| Payment and refund ledger (pay, full refund, cash nets) | Real | `PaymentService`, `PaymentServiceTest` |
| Report queries | Real | `reports/JdbcReportQueries`, `ReportService` |

**Verdict (updated after P10).** Every screen and the customer board read and write
real services. The demo layer is gone: no `ui/demo` class and no `ui.demo` key.
The 56 visual baselines pass, the accessibility gate now covers the payment and
refund dialogs, and the visual audit is re-issued at 8.5/10. The remaining risk is
hardware: no real printer, speaker or second monitor has been tried, and the
FileChooser dialogs are not driven in a test.

## Work packages

Each package ends with a test that proves it, not with a screenshot alone.

### P1. Order, token and status services

- Goal: create an order in one transaction, with a token, item and price snapshots,
  initial history, and a checked status machine.
- Files: `orders/OrderService`, `OrderServiceImpl`, `JdbcOrderRepository`,
  `Order`, `OrderLine`, `OrderStatus`; `tokens/TokenService`, `JdbcTokenRepository`.
- Depends on: payment selection for immediate payment (P2) and the zero-total
  decision (see Decisions).
- Exit test: parallel creates give unique consecutive tokens per day; a failure after
  token allocation rolls the number back; only listed status moves succeed; restart
  continues the sequence; item edits do not change saved lines.
- **Done 2026-12-09.** `OrderServiceTest` covers all five exit conditions, plus the
  zero-total, open-session, unpaid-completion and stale-status rules.

### P2. Payment and refund ledger

- Goal: full payment only, append-only rows, cached `payment_status` in the same
  transaction, refund with reason, session attribution.
- Files: `payments/PaymentService`, `PaymentServiceImpl`, `JdbcPaymentRepository`,
  `Payment`, `Refund`.
- Exit test: pay, refund, re-pay; cash and digital nets per `reports.md` fixture;
  concurrent duplicate pay or refund cannot create an invalid ledger; a cancelled
  order follows the decided rule; cash expectation uses the refund's own session.
- **Done 2026-12-09.** `PaymentServiceTest` covers all five exit conditions: full
  amount from the saved total, open-session rule, cancelled-order rule, append-only
  rows after refund and re-pay, duplicated pay and refund races, and session-based
  cash expectation with digital money excluded.

### P3. POS saves a real order

- Goal: replace `demo.save` with `OrderService.createOrder`, with the chosen method on
  the command so the payment lands in the same transaction as the order. Keep the real
  cash-session gate and the token feedback.
- Files: `PosView`, new `ui/CartModel` (cart moves out of `ui/demo`), `PosViewTest`.
- Depends on: P1, P2; print job creation from P5.
- Exit test: save with Cash writes one order, one item set and one payment; no open
  session opens the dialog and then saves; a failed save keeps the cart and shows a
  short reason; a double click creates one order; save stays under 200 ms at P95 on
  the target machine.
- **Done 2026-12-09.** `PosViewTest` and `CartModelTest` cover the real save, the
  unpaid choice and the cart kept on a failed save. `OrderServiceTest` proves the
  payment row and its audit land with the order; `OrderPaymentAtomicityTest` proves a
  failed payment rolls back the order and the token. The open-session dialog and the
  200 ms target are not tested yet; the speed target needs the target machine.

### P4. Orders: real list, pay, refund, reprint, announce

- Goal: query active orders from the service; keep filter and token/order search as
  queries, not in-memory demo filtering. Add the missing actions.
- UI: payment-status chip kept separate from the order-status chip; a Pay action for
  unpaid orders (method plus reference for digital); a Refund action for paid orders
  (reason required, full amount per the rule); Reprint and Announce enabled; a
  persistent print-failure banner with a reprint action; the context line shows the
  range and oldest order parts still open from Sprint 2.
- Files: `OrdersView`, new `ui/component/PaymentDialog`, `RefundDialog`, strings in
  both bundles, `OrdersViewTest`.
- Depends on: P2, P5.
- Exit test: a paid, refunded and re-paid order shows the right state; paying without
a session follows the refund-session decision; a failed print does not change the
order and shows the banner; search finds by token and order number after a restart.
- **Done 2026-12-10.** The screen reads `OrderService.activeOrders()` and shows a
  payment chip beside the status chip. Pay and Refund run off the FX thread against
  `PaymentService`, with the choices in `PaymentDialog` and `RefundDialog`. Announce
  works through the new `hardware.audio` queue; Reprint is unchanged. The list is one
  query, and the status filter and the token/order search run on that list, not as
  separate SQL. `OrdersViewServicesTest` proves a real refund and a second payment,
  and the refusal when no cash session is open. `OrdersViewTest` covers the filter,
  search, pay, refund error, announce, reprint and print banner. One action runs at a
  time, so a second click cannot send a second payment. The payment dialog shows the
  amount and starts on the default method from Settings, and the reference field is
  digital-only. OS speech, the speaker and the real keyboard remain unverified on a
  live screen.

### P5. Printer queue and receipt UI

- Goal: print job per order in the order transaction, one background worker, retry,
  failure kept, reprint as a new job, and a test print.
- Files: `hardware/printer` gateway, formatter, encoder, queue worker;
  `ReceiptFormatter`; print status surface in Orders and Settings.
- Depends on: decisions on auto-print-off, retry count and reprint content.
- Exit test: formatter and encoder tests without a device; injected gateway failure
  leaves the order intact and shows FAILED; restart re-queues PENDING/PRINTING;
  reprint adds a row and never changes the old job.
- **Done 2026-12-09.** The job row is written in the order transaction through
  `orders.OrderPrintQueue`; its after-commit event only wakes the single worker.
  `PrintQueueTest` covers the job made with the order, auto-print off writing none,
  three failed attempts ending `FAILED` with the order and payment intact, a reprint
  as a new row, restart re-queueing, and the worker thread. `ReceiptFormatterTest`
  and `EscPosEncoderTest` run without a device. Orders now has a working Reprint and
  a persistent failure banner; Settings has a working Test print. The file printer is
  the only gateway, so the 80mm device, its code page and the cut command are not yet
  verified; the banner is refreshed by a two-second poll, not by a service callback.

### P6. Kitchen and the ready board on real orders

- Goal: Kitchen query and transitions from the service; ready board driven by
  committed status events, rebuilt at startup, limited by `display_max_tokens`,
  newest first, 10-second highlight, removed on complete/cancel/preparing.
- Files: `KitchenView`, `BoardWindow`, new `ui/board/CustomerBoardState`,
  `SettingsView` screen picker, `hardware/display` stage control.
- Depends on: P1, P5 (announcement on ready), board decisions.
- Exit test: start the app with ready rows and see them; a late snapshot cannot
  overwrite a newer event; the hidden-older-token case is right; a missing second
  screen warns and keeps POS usable; an announcement failure is a small warning.
- **Part done 2026-12-10.** Kitchen reads `OrderService.activeOrders()` and moves
  each card with one guarded `changeStatus`, then reads again; rejected moves show a
  short reason. The board renders `CustomerBoardState` in three groups (`READY`,
  `PREPARING`, `PENDING`), newest first in each, each group capped by
  `display_max_tokens`, filled once from the database and then only from
  `OrderStatusChanged` after commit. A read that raced an event is dropped and read
  again. A ready token is highlighted for ten seconds; the first fill is not. The automatic announcement
  moved to `hardware.audio.OrderReadyAnnouncer`, which speaks only when
  `announce_auto` is on; `OrderReadyAnnouncerTest` proves it and the board update in
  one run. Still open: the Settings screen picker for the display and removing the
  last demo data (P9). A real second monitor is not tested.

### P7. Reports from real queries

- Goal: replace demo aggregation with branch-scoped, parameterized queries.
- UI: gross, refunds and net KPI tiles; order count by status; payment-method table;
  item-wise sales; cancelled and refunded lists; CSV for each; loading, empty and
  error states; a clear date-range label.
- Files: `reports/ReportService` and query classes, `ReportsView`,
  `ReportServiceTest`, `ReportsViewTest`.
- Depends on: P2 and the report date policy.
- Exit test: the fixture in `reports.md` gives the stated numbers, including a refund
  in a later session; no join multiplication with multiple items and payments; CSV
  escapes commas, quotes and newlines; the report is correct after a restart.
- **Part done 2026-12-10.** The date policy is decided: the range means business
  dates, and money rows group by the recording session's business date while orders
  and items use the order's date. `ReportService` builds one snapshot from separate
  aggregate queries, each branch-scoped and bound. The screen shows gross, refunds,
  net and order tiles, orders by status, payments and refunds by method, item sales,
  and the cancelled and refund lists, with loading, empty and error lines. One CSV
  holds every section. `ReportServiceTest` runs the worked fixture with the refund in
  a later session, the join-multiplication probe, status counts, branch scoping and a
  second read; `ReportCsvTest` covers the quoting and formula guard. Unverified: none
  of the rows on a real database were read on screen; the figures come from a seeded
  test database.

### P8. Settings: make every control work

- Goal: enable test print, test announcement, test display, Backup now and Restore;
  add the board screen choice and the print failure reason; remove the demo reset and
  every "not built" note.
- UI: backup runs in the background with progress and a result line; restore asks for
  confirmation and a safety copy; test actions show a pass or fail result, never a
  modal that blocks POS.
- Files: `SettingsView`, `backup/BackupService`, `hardware` test hooks,
  `SettingsViewTest`.
- Depends on: P5, P6 and the backup decisions.
- Exit test: a backup while orders are written restores the same data; unwritable
  folder and corrupt backup show short errors; retention keeps the configured count
  and never deletes unrelated files; every button now performs its action.
- **Part done 2026-12-10.** `backup/BackupService` writes `VACUUM INTO` snapshots
  named `tiffinly-<auto|manual|safety>-YYYYMMDD-HHmmss.db`, adds `-2` on a second
  collision, and prunes only `auto` files after a new automatic snapshot. One
  automatic snapshot runs at each start, off the FX thread. A restore checks the
  candidate (integrity check, our tables, schema not newer), writes a safety
  snapshot, stages the copy and is installed before the pool opens at the next
  start; the old file and its sidecars move to one `before-restore` name. Settings
  now has Backup now, Restore, Test announcement and Test display, a monitor choice
  with a missing-screen warning, and the printer failure reason; the demo reset and
  every "not built" note are gone. Startup now blocks on a damaged database and
  offers the checked snapshots in `<data dir>/backups`. Still open: the automatic
  snapshot on session close and exit. Unverified: no real
  printer, speaker or second monitor was tried, and the FileChooser dialogs were not
  driven in a test.

### P9. Remove the demo layer and finish the cross-cutting states

- Goal: delete `ui/demo` and `demo-state.tsv` use; wire the real beans into
  `TiffinlyApplication`; remove every "Demo data" chip and `settings.demo*` key.
- Cross-cutting: one loading pattern (`Skeleton`, `ProgressIndicator`) for each async
  load; one error pattern with a next action; empty state on every data screen; all
  new text in English and Nepali with bundle parity; focus and accessible names on
  every new dialog and control; keyboard shortcuts `Ctrl+P` and `Ctrl+R`; the unsaved
  -settings marker from the audit; the POS session context header (V-53).
- Exit test: no reference to `ui.demo` outside `ui` history; a full walkthrough runs
  on the real database: open session, sell paid and unpaid, see it in Orders and
  Kitchen, mark ready, see and hear the board, pay the unpaid order, refund it,
  reprint, close the session with the right expected cash, read the reports, restart
  and find the same data.
- **Part done 2026-12-10.** `ui/demo` and `DemoStoreTest` are deleted, and `ui.demo`
  left both bundles; `TiffinlyApplication` already built every view from real beans.
  Each async read now has one loading pattern (a `Skeleton` in the POS grid, the
  Orders table, the Kitchen grid and the Cash body) and one failure pattern with a
  Retry action on Orders, Kitchen, Cash, Menu and POS. Orders and Kitchen no longer
  show an empty state before their first read lands. The POS header shows the
  business date, the session state and the operator (V-53), read from `CashService`
  and refreshed when the screen is shown again. Settings shows an unsaved marker
  beside Save, and it clears on save. `Ctrl+P` reprints the selected order and
  `Ctrl+R` announces it; Settings lists both. All new text is in both bundles.
  The final walkthrough is now a kept test: `EndToEndDayTest` runs the full day on a
  copy of the operator database and checks the restart. It sells through the services
  the POS calls, not through the POS screen. 173 tests pass, and the 16 changed POS
  and Settings baselines were regenerated.

### P10. Gates and evidence

- Regenerate the 56 visual baselines and review each changed screen in both languages
  at four sizes; accept only intended changes.
- Keep `ContrastTest`, `StyleContractTest` and `AccessibilityTest` green; extend the
  accessibility gate to the new dialogs.
- Run the real screen-reader pass, the five-user first-glance test, and re-issue
  [visual-audit](visual-audit.md) with evidence. This closes the items still open in
  [premium-plan](premium-plan.md).

**Done 2026-12-10, with three items left open.** All 56 baselines were compared and
8 Reports images were regenerated after a real fix: the payment table had no
`reports.refunds` key, so its refund column header was blank. The key is now in both
bundles. `AccessibilityTest` has a sixth test that builds `PaymentDialog` and
`RefundDialog` without showing them, then checks every field name, the text of every
payment method, the base style of every button and the new 40px dialog button height.
The full suite is 174 tests. The [visual audit](visual-audit.md) is re-issued: all 65
findings closed, 8.5/10, and six new items (N-01 to N-06). N-01 closed on 2026-12-11:
the Kitchen cards now share the row from 1600px up, with even rows and an unclipped
long order; eight Kitchen baselines were regenerated and reviewed, and the suite is
177 tests. Still open: the real screen-reader run, the five-user first-glance test, a
native-speaker copy review, the `रू` mono face, and the hardware paths.

## Order and estimate

| Step | Package | Engineer-days | Hard dependency |
| --- | --- | --- | --- |
| 1 | P1 orders, tokens, status | 4 | zero-total decision |
| 2 | P2 payments, refunds | 3 | refund and re-payment decisions |
| 3 | P3 POS real save | 2 | P1, P2 |
| 4 | P5 printer queue | 3 | print decisions |
| 5 | P4 Orders actions | 3 | P2, P5 |
| 6 | P6 Kitchen and board | 3 | P1, P5 |
| 7 | P7 reports | 4 | P2, report date policy |
| 8 | P8 settings, backup and restore | 3 | P5, P6, backup decisions |
| 9 | P9 demo removal and states | 3 | all above |
| 10 | P10 gates and evidence | 2 | all above |

Total: about 30 engineer-days for one engineer. Steps 1, 2, 4, 7 and the backup part
of 8 are backend slices; they are listed because the UI cannot be finished without
them. If only the UI can move now, P9's cross-cutting states and the P4 limiter (context
line, print banner shell) can start, but no screen can leave "sample" without its
service.

## Decisions that block the plan

These are copied from [open decisions](open-decisions.md) because a screen must not
invent the answer.

| Decision | Blocks |
| --- | --- |
| Zero total and free orders | P1, P2, POS with a zero-total cart |
| Order dating while an open session's date has rolled over | P1, P4, P7 |
| Report date range: transaction time or business date | P7 label and totals |
| Cancelled and refunded order may be paid again | P2, P4 Pay action |
| A refund needs an open session | P2, P4 refund flow |
| Auto-print off: no job or held job | P5, P3 |
| Retry count wording | P5 status text |
| Reprint content and format | P5 reprint |
| Announcement backend, language and digit style | P6, P8 test announcement |
| Order notes: show or edit | POS and receipt |
| Board: repeat readiness, tied timestamps, restart highlight | P6 |
| Backup naming, retention and restore choice | P8 |

## Definition of done

- Every rail entry and the customer board read and write real data only.
- Every button does its action or is absent; no visible "not built" control remains.
- Every async action shows progress, success or a short failure with a next step.
- English and Nepali have the same keys, and no new hard-coded text.
- The full test suite passes, including new service, view and baseline tests.
- A fresh reviewer re-runs the audit and the premium gates on the real database.
