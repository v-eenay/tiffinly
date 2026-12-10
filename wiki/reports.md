# Reports and CSV

Source: specification section 10. Reports are read-only query classes in `reports`, always branch-scoped and parameterized by date range. No write-back and no PDF export. The exact date-range and cancellation policies called out in [open decisions](open-decisions.md) must be settled before results are presented as final accounting figures.

## Decided date policy

**Decided 2026-12-10:** a report range means business dates, both ends included. Payments and refunds group by the business date of the cash session that recorded them; order counts and item sales group by the order's `business_date`. No report compares offset timestamps, so a session that stays open across the cutoff keeps its captured date and a refund in a later session counts on the later day. See [open decisions](open-decisions.md).

## Definitions

| Report | Source and calculation |
| --- | --- |
| Gross sales | Sum `payments.amount_paisa` for payment `created_at` in range. |
| Refunds | Sum `refunds.amount_paisa` for refund `created_at` in range. |
| Net revenue | Gross payments minus refunds. Revenue follows payment/refund date, not original order date. |
| Daily/monthly revenue | Net revenue grouped by the linked cash session's `business_date` day/month. |
| Order count | Orders by `orders.business_date`, split by status; cancelled orders separately counted. |
| Item-wise sales | `order_items` from non-cancelled orders, grouped by historical `item_name`, with quantity and line totals. Not a payment-ledger revenue report. |
| Payment method | Payments less refunds for each method. |
| Paid vs unpaid | Counts and totals grouped by `payment_status` for non-cancelled orders; placement/display of `REFUNDED` is unspecified. |
| Cancelled orders | Token, reason, total and payment/refund state. |
| Refund records | Order, amount, method, reason and time. |
| Daily cash close | Opening float, cash payments, cash refunds, expected, counted, difference; flag cancelled-and-paid orders lacking refund. |

All report types need CSV export. Keep monetary aggregation in integer paisa; formatting belongs at the export/display boundary. Values with commas, quotes or line breaks require a proper CSV writer. Include consistent headers and preserve values faithfully; decide encoding and whether to protect spreadsheet users against formula interpretation as an implementation security choice, not a financial rule.

## Query correctness

- Use `payments.cash_session_id` for payment grouping and `refunds.cash_session_id` for refund grouping; a refund can occur in a different session from its payment. An order's original session is not necessarily the payment/refund session.
- Aggregate payments, refunds, and order items separately before joining. Joining multiple one-to-many tables directly multiplies rows and inflates sums. Apply branch scoping via the parent order/session consistently.
- Gross and refund amounts use transaction timestamps according to spec; day/month grouping uses the session business date. These are not automatically equivalent around cutoffs or long-running sessions. Do not silently substitute one for the other.
- Compute date boundaries in Java and use bound parameters rather than SQLite `strftime` in business queries. Half-open instant intervals (`>= start`, `< end`) are useful for timestamp ranges once local-zone semantics are decided. Canonicalize timestamps before using text comparisons; different offsets or precision can break chronological lexical ordering. Grouping by stored `YYYY-MM-DD` text is not the same operation as comparing arbitrary offset timestamps.
- Apply cancellation rules only where specified. A payment remains gross sales after cancellation until explicitly refunded; item sales exclude currently cancelled orders. A payment or refund may legitimately happen later than the order date.
- A closed-session stored `expected`, `counted`, and `difference` represent the immutable close snapshot. Explain any reconciliation mismatch; don't rewrite closed records to make a report balance.

## Worked fixture

Session A: opening 10,000; two separate cash payments of 5,000 and 15,000; one digital payment of 15,000; a full cash refund of the 5,000 payment; counted 24,500 paisa. Cash expected = 25,000, difference = -500; gross = 35,000, refunds = 5,000, net = 30,000. Cash method net = 15,000; digital method net = 15,000. Each payment belongs to its own order. If the refund happens in session B instead, subtract it from B's cash expectation and group it under B's business date, not A's. The exact date range selector for the two sessions remains a decision.