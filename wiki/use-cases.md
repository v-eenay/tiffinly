# Use cases and outcomes

These are analytical descriptions of source specification sections 5, 7-13, not additional business policies. An operator can perform multiple responsibilities because the MVP has one seeded user and no login. The [decision log](open-decisions.md) identifies behavior that is not sufficiently specified to implement confidently.

## UC-01: Maintain the menu

**Trigger and actor:** operator creates/edits categories and menu items, changes ordering or availability, or archives an item.

**Input:** category/item name, price in paisa, category, ordering and availability as applicable. Exact input limits are not specified.

**Outcome:** subsequent orders use the current available, non-archived item and its current price. Prior order item names and prices remain unchanged. Item archive is not deletion. Unavailable items remain visible but disabled on POS. The effects of category-level availability/archive are open questions.

## UC-02: Open a session and save an order

**Trigger and actor:** cashier enters a cart and chooses Save. A session must be open; otherwise the UI requests opening float and opening a session first. Only one session may be open for the branch.

**Input:** at least one valid available, non-archived menu item and positive quantity, payment selection, and optional payment reference where applicable. Digital payment has been verified manually outside the app. A zero-value order's payment behavior is unresolved.

**Success:** in one transaction the system allocates a token for the order's business date, snapshots name and unit price, calculates the total, inserts the order and initial status history, optionally records full payment, and creates the specified initial print job. After commit, the UI shows the token for two seconds and clears the cart; print processing does not block the next order. The exact interaction with `print_auto=false` is unresolved.

**Alternatives:** select Unpaid to save without a payment. Invalid/unknown/unavailable items or quantities are rejected. A known failed transaction leaves no partial order or consumed token; the cart can be corrected or retried. Printer failure after commit leaves the order saved and is shown separately.

## UC-03: Prepare, announce and complete

**Trigger and actor:** staff act on a saved order in Orders or Kitchen.

**Success:** use only the permitted transitions in [domain rules](domain.md#order-status-machine); each writes history. `PENDING -> READY` is allowed. A committed transition to `READY` updates the display and, when automatic announcements are enabled, queues audio. Completing removes the token from the board. If payment status is `UNPAID`, the UI requires explicit confirmation, which is audited.

**Alternatives:** `PREPARING -> PENDING` and `READY -> PREPARING` correct a mistaken status; returning from ready removes the token. A stale or forbidden transition is rejected without extra history. A display/audio failure does not roll back status. Terminal `COMPLETED` and `CANCELLED` cannot transition further. Treatment of `REFUNDED` at completion is open.

## UC-04: Cancel a paid or unpaid order

**Trigger and actor:** operator cancels a `PENDING`, `PREPARING` or `READY` order and supplies a reason.

**Success:** status changes to `CANCELLED` with history and audit; a ready token is removed. Payment records and payment status are not automatically changed. If `PAID`, prompt for a separate refund action; a cancelled paid order without refund is flagged at close.

**Alternatives:** cancellation without reason or from `COMPLETED` is rejected. Declining the refund prompt leaves the payment intact. The policy for paying again after a cancelled order is refunded conflicts across the source and must be resolved.

## UC-05: Record payment or full refund

**Payment trigger:** operator records the method and optional reference on a non-cancelled order with `UNPAID` or `REFUNDED` status. An open session is required. The amount is the entire saved total. On success a payment row and `PAID` status are committed together with audit; digital verification remains manual.

**Refund trigger:** operator supplies a reason for a `PAID` order, whether cancelled or not. A new refund row references the active payment, carries its full amount and method, and changes the cached status to `REFUNDED` with audit. The refund is attributed to the session where recorded; whether an open session must exist is unresolved. A cash refund affects that session's expected cash.

**Alternatives:** no partial payment or refund. Ledger entries are not edited/deleted; payment/refund/re-payment creates additional rows. Duplicate/concurrent requests must not result in two active payments or double refunds. The conflicting cancelled re-payment rule is listed in the decision log.

## UC-06: Close, review and export

**Trigger and actor:** operator closes the open cash session, then reviews reports as needed.

**Input and outcome:** enter nonnegative counted cash and optional note. System calculates `opening float + session cash payments - session cash refunds` and `counted - expected`, saves both with the close and audit. Active orders cause a warning but do not prevent close. Closed session is immutable. Automatic backup after close is independent of the close result.

**Reports:** use the specified branch/date filters, separately defined order/item and ledger measures, and export any report as CSV. There is no PDF export. Several date-range, cross-session and correction rules remain open; see [reports](reports.md) and [open decisions](open-decisions.md).

## UC-07: Recover and keep operating

**Device failure:** printer failure is surfaced with a failed job and reprint action; audio failure is a non-blocking warning with repeat; a missing second screen hides the display and leaves POS usable. These failures do not undo committed business records.

**Restart:** SQLite recovers committed state from a process crash; re-queue `PENDING`/`PRINTING` jobs and rebuild the board from `READY` orders. Physical printing may have occurred before the crash, so a replay can produce a duplicate.

**Backup/restore:** create consistent live backups on start, session close and clean exit, or manually. Restore validates the chosen backup and schema, preserves the current database, replaces it and restarts. Corrupt database at startup blocks normal use and offers restore. The exact preservation and rollback procedure still requires a design decision; see [operations](operations.md).

## Scenario for checking the model

Assume a normal positive-price order and default midnight cutoff. Open a session with 10,000 paisa, save order `001` containing two items at 5,000 paisa each and record `CASH`: order total and payment are 10,000. Mark it `READY`, then `COMPLETED`; the ledger remains paid and the board no longer shows `001`. A later explicit full cash refund is 10,000, sets payment status `REFUNDED`, and does not change completed order status. If it is recorded in the same open session, expected cash returns to 10,000; if recorded in a later session, that later session carries the cash refund. Whether a refund is allowed with no open session is unresolved.