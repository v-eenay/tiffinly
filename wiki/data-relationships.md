# Data relationships and lifecycle

This is an analytical view of the proposed schema in specification section 6.3, not executable DDL. See [database](database.md) and the [exact source schema](../initial-tech-docs/Tiffinly%20Technical%20Specification.md#63-schema-v001) for columns, constraints and indexes. The distinction between a database constraint and a service rule matters: the schema alone does not enforce every relationship described below.

## Main relationships

```mermaid
erDiagram
    BUSINESS ||--o{ BRANCH : contains
    BRANCH ||--o{ USER : has
    BRANCH ||--o{ CATEGORY : has
    CATEGORY ||--o{ MENU_ITEM : groups
    BRANCH ||--o{ CASH_SESSION : has
    BRANCH ||--o{ ORDER : owns
    CASH_SESSION ||--o{ ORDER : opened_during
    ORDER ||--|{ ORDER_ITEM : contains
    MENU_ITEM o|--o{ ORDER_ITEM : snapshots
    ORDER ||--o{ STATUS_HISTORY : records
    ORDER ||--o{ PAYMENT : receives
    PAYMENT ||--o{ REFUND : references
    ORDER ||--o{ REFUND : has
    CASH_SESSION ||--o{ PAYMENT : records
    CASH_SESSION ||--o{ REFUND : records
    ORDER ||--o{ PRINT_JOB : produces
```

An order must have at least one item by service rule; the DDL alone does not enforce it. `order_items.menu_item_id` is nullable in the DDL, although the create-order flow requires a valid menu item. The DDL permits multiple refunds per payment; full-refund rules require preventing duplicate active refunds. History starts with an initial row by service rule. Additional branch FKs exist on menu items and on other branch-scoped records; the diagram is intentionally not an exhaustive foreign-key diagram. `daily_tokens` and `settings` use composite branch keys; `audit_logs` has an entity type/ID rather than an FK to every possible entity.

## Entities and responsibilities

| Record | Identifier and relationship | Meaning and lifecycle |
| --- | --- | --- |
| Business / branch | UUID; branch references business. | Seed one of each. Branch is the data-scoping boundary even though there is no multi-branch UI. |
| User | UUID; belongs to branch. | One seeded default `ADMIN` is the recorded actor; no person-level authentication. |
| Category / menu item | UUID; item references category and branch. | Mutable current catalog; item price is nonnegative, availability can change, items are archived. Cross-branch category consistency requires service validation. |
| Daily token counter | `(branch_id, business_date)`. | Mutable last allocated number. It is not an order and rolls back when creation rolls back. |
| Cash session | UUID; belongs to branch and has open/close actors. | Open at most once per branch at a time; when closed, financial close fields are immutable. More than one closed session can exist on the same business date. |
| Order | UUID; branch, creation session and creator. Unique branch/date/token and branch/order number. | Holds a fixed business date and two independent state values: preparation status and cached payment status. |
| Order item | UUID; references order and optionally menu item. | Historical item name, unit price, quantity and line total; menu edits do not rewrite it. |
| Status history | UUID; order and actor references. | Initial state and each transition with from/to, time and optional/required reason. Append-only. |
| Payment | UUID; references order, recording session and actor. | Full order amount and method/reference. Multiple rows are allowed over pay/refund/re-pay cycles; append-only. |
| Refund | UUID; references original payment, order, recording session and actor. | Full original amount and method, mandatory reason. Append-only. Recording session can differ from original payment session. |
| Print job | UUID; references order. | Persisted job lifecycle `PENDING`, `PRINTING`, `DONE`, `FAILED`; reprint is a new job. It is not proof the physical printer produced exactly one copy. |
| Audit log | UUID; branch and actor, entity type/ID, action, details and time. | Append-only record accompanying required state changes/confirmation. Schema does not define a universal details format. |
| Setting | `(branch_id, key)` plus string value and update time. | Mutable override; missing key uses code default. |

Branch queries for tables without direct `branch_id` must join through their owning order/session. Matching an ID alone does not establish that order, session, actor, item, payment and refund all belong to the same branch. The specification does not define a data-retention duration; do not infer that archival or backup retention authorizes deletion of financial history.

## Financial and status relationships

For a normal positive-value order: initially `UNPAID` with no payment; a full payment changes it to `PAID`; a full refund linked to that active payment changes it to `REFUNDED`; another permitted payment creates a new row and changes it back to `PAID`. Preparation status can independently be `PENDING`, `PREPARING`, `READY`, `COMPLETED` or `CANCELLED`. A completed order can be refunded; a paid cancelled order remains paid until a separate refund. Cancelled-order re-payment is contradictory in the source and must be resolved.

Each order item stores `unit_price_paisa * quantity` and each order stores the sum of its lines. A payment must equal the order total; a refund must equal the active payment, not a portion of it. Those arithmetic relationships, one active payment and payment-status/ledger consistency are service invariants, not fully enforced by the proposed DDL. A cash session's expected amount is calculated from ledger rows referencing that session, not all orders created in it. The negative-expected-cash case is an open decision.

## Time and identity

| Field/concept | Means | Do not confuse with |
| --- | --- | --- |
| `orders.business_date` | Business date fixed when that order was created. | Local calendar date of a later payment or refund. |
| `cash_sessions.business_date` | Business date captured for the session. | An order's date if a session crosses cutoff; policy is unresolved. |
| `payments.created_at` / `refunds.created_at` | Time each ledger record was made. | Order creation date or session date. |
| `ready_at` | A ready timestamp on the order; re-entry semantics unresolved. | A fully specified ordering rule for multiple ready transitions. |
| `orders.id` | Stable UUID used as identity. | Token number, which repeats on each business day. |
| `order_no` | Date and token formatted as a human-readable label. | Identity or necessarily a globally unique cross-branch value. |

The system has no explicit customer or customer-account entity, inventory stock ledger, payment provider transaction entity, or authentication session in the proposed schema. Their absence is a scope fact, not an instruction to add them.