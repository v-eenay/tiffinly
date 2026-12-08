# Service flows and transactional contracts

These flows translate specification sections 4, 5 and 7 into implementation checkpoints. Commands and result types are descriptive, not a pre-existing API. All mutations and their required history/audit rows are committed together; UI dialogs and hardware I/O happen outside transactions. See [open decisions](open-decisions.md) before choosing behavior in gaps.

## Create an order

Input: requested menu item IDs and quantities, optional order note, chosen payment mode and optional payment reference. The UI cart is a draft, not a persisted order.

1. Reject empty cart and nonpositive quantities; require the branch's open session. Load authoritative menu records, reject unknown, unavailable or archived items. Compute business date once using an injectable clock/cutoff.
2. Within the single write transaction allocate the per-branch/date token, determine `order_no`, snapshot each item name and price, calculate exact totals and insert `orders` with `PENDING` and `UNPAID`, order items and initial status history.
3. For an immediate selected payment, insert a full payment in the same transaction, set `PAID`, and include the required payment audit. For `Unpaid`, leave it `UNPAID`.
4. Insert an initial `PENDING` print job with `TOKEN` or `RECEIPT` kind according to the receipt setting. How `print_auto=false` changes this step is unresolved.
5. Publish `OrderCreated` inside the transaction for after-commit listeners. Commit. Return the committed identity and token; the cashier can proceed while printing runs separately.

The specification says both that the token upsert is the first transaction statement and that cash/menu validation reads precede it. Do not assume both are true. A viable engineering approach is compute the date before the transaction, start the write transaction with the upsert, and revalidate session/items within that transaction; any rejection rolls the counter back. Verify the actual JDBC/Spring transaction behavior and resolve cutoff/session edge cases before relying on this ordering. Another approach requires an explicitly acquired write transaction and tested transaction-manager support. Reads outside the transaction alone cannot guarantee valid state at commit.

Repeated save input must not create unintended duplicate orders: disable the save action while an attempt is in flight and preserve cart on an uncommitted failure. If the commit outcome is genuinely unknown, do not blindly retry; surface the uncertainty and check persisted orders. Only a known rolled-back `SQLITE_BUSY` operation is eligible for the specified one retry.

## Change order status

Input: branch, order ID, expected current status, desired status, cancellation reason when applicable, actor and explicit unpaid-completion confirmation when needed. In a transaction, load/validate current order and allowed transition, execute a guarded update, insert status history and required audit, publish `OrderStatusChanged`, and commit. If the guarded update affects zero rows, reject the stale attempt and report the current status. The hardware/display listener reacts after commit; its failure cannot alter the transition.

Keep confirmation outside the transaction, then revalidate order/payment state inside the transaction. If a changed state invalidates the operator's earlier confirmation, do not infer consent.

## Record a payment

In one transaction, confirm the order belongs to the branch, is not cancelled, is `UNPAID` or `REFUNDED`, and an open cash session exists. Take amount from the saved order total, not a UI-supplied number. Record method/reference/actor and current session, change payment status to `PAID`, and write audit. Concurrent attempts must not both pass on a stale status. Publish payment event if needed, in the transaction, for after-commit handling. Do not call a digital provider: payment verification is manual.

This describes the source's section 7.3 payment flow. Its restriction on cancelled orders conflicts with the unqualified re-payment rule in section 5.6; see [open decisions](open-decisions.md) before implementing the cancelled-and-refunded case.

## Refund

In one transaction, verify `PAID`, find the single active payment, require a reason and use the original method and amount. Insert the refund linked to that payment, order and recording session; set `REFUNDED` and audit. Guard against duplicate refunds and concurrent pay/refund operations. Session availability for refund is an open question. The subsequent refund prompt after cancellation must never be treated as authorization to refund without an explicit action.

## Open and close a session

Open: derive the business date, validate nonnegative float, insert session with seeded actor and audit. Database partial unique index prevents two simultaneous open sessions. Translate a unique violation into a clear already-open result.

Close: gather any warning and counted cash from the UI before the write transaction. Inside it, revalidate the session is still open, calculate expected cash using only that session's cash ledger entries, persist expected/count/difference/note and close actor/time, and audit atomically. Avoid a concurrent payment being posted to a session that closes underneath it. Schedule backup after commit; backup failure is a warning, not a failed close.

## Failure and events

| Boundary | Expected behavior |
| --- | --- |
| Validation or database failure before commit | Roll back all changes, including token, history and print job; preserve cart for correction/retry. |
| Process dies after commit, before print | Persistent pending/printing jobs are recovered at startup; print may be duplicated if the physical printer completed before the crash. |
| After-commit listener or device fails | Committed order/payment remains intact; show appropriate warning, persist job failure when applicable. |
| `SQLITE_BUSY` | Use configured timeout and retry the whole known-rolled-back service operation once, then return a clear error. |

Spring transaction-bound listeners without an active transaction are not invoked by default. Publish while the transaction is active; a post-commit callback should only enqueue work, not perform hardware I/O on the calling thread. If a callback must write to the DB, use a properly separate transaction/worker and test it; never assume the original transaction can commit further writes.