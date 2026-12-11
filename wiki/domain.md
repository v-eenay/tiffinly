# Domain rules

Product rules come from specification sections 5, 7 and 16. For operational ambiguities, see [open decisions](open-decisions.md). IDs below are UUIDv7 strings; a display number is not an identity.

## Business day and tokens

At creation, compute the business date from local date/time and `business_day_cutoff` (default `00:00`): a local time strictly before the cutoff belongs to the previous calendar date; otherwise use the current date. Capture the date once on the order; never recalculate it after settings change. Cash sessions and token sequences use the same calculation. Inject a clock and local zone into logic/tests; do not make SQL date functions the source of the business rule. Exact behavior for changing time zone, cutoff while a session is open, and an overnight session is unresolved.

Examples for cutoff `04:00`: 2026-12-09 03:59 is business date `2026-12-08`; at 04:00 it is `2026-12-09`. At midnight cutoff, all times on the local calendar date belong to that date.

Each `(branch_id, business_date)` has its own increasing sequence starting at 1. Display token as at least three digits: `1` -> `001`, `1000` -> `1000`; persist the integer. Format `order_no` as `ORD-YYYYMMDD-NNNNN` with at least five sequence digits. Use `orders.id` as identity. Tokens for committed orders, including cancelled ones, must never be reassigned. The allocation and order insert share a transaction; rollback also undoes allocation, so a failed save does not consume a token. See [database](database.md).

## Menu and money

Categories and items support create, edit, ordering and availability; items are archived, not deleted. Unavailable or archived items cannot be added to new orders. The POS displays unavailable items disabled. Snapshot each ordered item's name and unit price into `order_items`; menu edits must not rewrite prior items or totals.

Money is signed 64-bit integer paisa in Java, SQL and DTOs, never floating point or `BigDecimal` for stored/computed amounts. Example: NPR 125.50 = `12550` paisa. `line_total = unit_price_paisa * quantity`; `order_total = sum(line_total)`. Check for integer overflow rather than silently wrapping. No tax or discount. Display `NPR 125.50`; whole amounts may use `NPR 125`. Prices and totals can be zero in the schema, but payment/refund rows require positive amounts; resolve zero-total handling before implementing it.

## Order status machine

| Current | Allowed next states |
| --- | --- |
| `PENDING` | `PREPARING`, `READY`, `CANCELLED` |
| `PREPARING` | `READY`, `PENDING`, `CANCELLED` |
| `READY` | `COMPLETED`, `PREPARING`, `CANCELLED` |
| `COMPLETED` | none |
| `CANCELLED` | none |

Create an initial history row when the order is inserted. Every subsequent transition records prior state, next state, actor, time and optional reason in `order_status_history`. A nonempty reason is required for cancellation. Use a compare-and-set update constrained by order ID, branch and expected prior state; zero affected rows means reject and show the actual current state. Write history only if the update succeeds, in the same transaction. Update `ready_at` or `completed_at` as relevant; behavior when moving back and re-entering READY remains unspecified.

After commit, a status change moves the token on the customer board: `PENDING`, `PREPARING` and `READY` orders each show a token, and a move to `COMPLETED` or `CANCELLED` removes it. Entering `READY` also queues an announcement when enabled. The board shows the token and the state only. `PENDING -> READY` is explicitly allowed. Completion while `UNPAID` requires explicit UI confirmation, recorded in audit; the service boundary must receive proof of the confirmation rather than relying on a UI-only check.

Cancellation is allowed only from the first three states and never changes the payment ledger. For a `PAID` cancellation, prompt for a separate, explicit refund; do not refund automatically. A cancelled-and-still-paid order is flagged in the daily close.

## Payment and refund ledger

Order payment status is independent of order status: `UNPAID`, `PAID`, `REFUNDED`. Methods are `CASH`, `FONEPAY`, `ESEWA`, `KHALTI`. Staff manually verify digital transfers; the optional reference is a staff-entered string, not gateway confirmation.

- No partial payment: each payment is the entire order total. An unpaid order may be prepared, completed with confirmation, and paid later.
- A separate payment requires a non-cancelled order, current payment status `UNPAID` or `REFUNDED`, and an open cash session. A new payment row and `PAID` cached status are written atomically with audit.
- Full refund only: an order must currently be `PAID`; refund the active payment's entire amount using its original method, with mandatory reason. Insert a refund row, set `REFUNDED` and audit in the same transaction. Refunds are allowed on cancelled and non-cancelled paid orders.
- A `REFUNDED` order may be paid again, producing a new payment row. Payment and refund rows are never edited or deleted. The general re-payment rule does not exclude cancelled orders, while the separate payment flow does; the cancelled-and-refunded case requires a decision before implementing it.
- Each payment and refund is attributed to the session in which it was recorded. Cash refunds reduce the expected cash of the refund's session, not necessarily the payment's original session. A refund requires a session association, but whether an open session is required explicitly is unresolved.

The cached `orders.payment_status` must agree with the ledger in the same transaction. `UNPAID` represents no recorded payment; `PAID` means a currently active full payment; `REFUNDED` means the last paid amount has been fully refunded with no later active payment. Match refunds to their payment ID, not merely an order's gross sum. Enforce that concurrent or repeated actions cannot create two active payments or double-refund a payment. Exact active-payment query, ordering and database constraints must preserve these invariants.

## Cash sessions

At most one open session per branch. Opening records the business date, actor, opening time and nonnegative opening float. New orders require an open session. Closing records closing actor/time, nonnegative counted cash, optional note and:

```text
expected_cash_paisa = opening_float_paisa
                    + sum(CASH payments recorded in this session)
                    - sum(CASH refunds recorded in this session)
difference_paisa    = counted_cash_paisa - expected_cash_paisa
```

Example: opening 10,000; cash payments 35,000; cash refunds 5,000; counted 39,500 paisa -> expected 40,000; difference -500. Digital payments/refunds do not enter this cash formula. Negative difference is valid. A closed session is immutable: correction uses an audit-logged adjustment note on the next session or a correction row, neither of which has a complete specified schema. Warn about `PENDING`, `PREPARING`, or `READY` orders but allow close. Closing is available to the single seeded actor.