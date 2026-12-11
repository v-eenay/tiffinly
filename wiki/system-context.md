# System context

This page is the entry point for someone who has not worked on Tiffinly. The [source specification](../initial-tech-docs/Tiffinly%20Technical%20Specification.md) version 1.0 supplies the product rules, with later user requirements for latest stable versions, self-contained installation and scalability documented in [technology and distribution](technology-and-distribution.md) and [scalability](scalability.md). [Open decisions](open-decisions.md) records gaps and conflicts, not approved changes.

## Purpose and boundary

Tiffinly is an offline point-of-sale (POS), order and token system for one school canteen on one computer. It records orders and manually confirmed payments, tracks preparation, displays and announces ready tokens, and reconciles cash. Its priorities are fast cashier operation, preservation of saved orders and correct money. The precise power-loss guarantee needs a decision because the specified database setting has a limitation; see [database](database.md).

Inside the system: one desktop application and one local database; POS, menu, orders, kitchen, cash, reports, settings, backup and a ready-board window; print and audio integrations. Outside: the people using the app, canteen customers, the printer, speaker, optional second monitor, removable backup storage and the external services used by customers for digital payments. No payment provider integration or automatic verification exists.

## People and external interactions

| Participant | Interaction with Tiffinly | Important limitation |
| --- | --- | --- |
| Cashier / operator | Opens cash session, builds orders, manually records payment, manages orders, refunds, close and reports. | Single app account; no login or role enforcement is specified. |
| Kitchen staff | Views pending/preparing orders and marks work preparing or ready. | A functional responsibility, not a separate authenticated user. One operator may perform both functions. |
| Customer | Receives a printed token and observes or hears readiness; may pay cash or externally by a digital method. | Customer does not interact directly with the application or verify digital payment through it. |
| Local operator maintaining the app | Configures devices, initiates backup/restore and responds to warnings. | The specification does not define a separate administrator login. |
| Printer, speaker and monitor | Receive print output, spoken announcements and displayed ready tokens. | Device failure must not undo order or payment data. |
| Digital payment service | Customer and staff handle the actual transfer outside Tiffinly; staff record method and optional reference. | No gateway, QR generation, transaction lookup or automatic verification. |

The seeded `ADMIN` user is the audit actor in the MVP. `CASHIER` and `KITCHEN` values exist in the proposed schema for future use, but do not imply multiple users, authentication or permission checks in this release.

## Typical operating cycle

1. Operator opens a cash session with an opening float and maintains menu availability.
2. Cashier builds a cart, selects unpaid or a payment method, and saves. The system commits an order with a daily token and item/price snapshots; a paid checkout also records a payment in the same transaction. Printing happens after commit.
3. Staff mark the order preparing and/or ready. The ready board and announcement react after the ready transition commits.
4. Staff mark it completed on collection. Unpaid completion requires confirmation and an audit record. An order can instead be cancelled from an allowed nonterminal state with a reason; a paid cancellation prompts for a separate refund.
5. Staff record any later payment or full refund. At close they enter counted cash; the system stores expected cash and the difference. Reports and CSV exports use the saved records.
6. Backups are made automatically and manually. On restart, unfinished print work is recovered and the ready board is rebuilt from saved ready orders.

This is a common path, not a mandatory order of all activities: unpaid orders may be prepared, and closing with active orders is allowed after a warning. A cancelled order is terminal in the preparation state machine; payment state is separate. Detailed alternate flows are in [use cases](use-cases.md).

## Terms

| Term | Meaning |
| --- | --- |
| Cart | Unsaved selection of menu items and quantities in POS. It is not a committed order. |
| Order | Saved request for items, with identity, preparation status, payment status, snapshots, business date and token. |
| Token | Daily sequence number shown to staff/customer, padded for display; not a global order ID. |
| Order number | Formatted label `ORD-YYYYMMDD-NNNNN`; UUID is the real order identity. |
| Business date | Date assigned using local time and configurable cutoff; it can differ from calendar date and is fixed on each order. |
| Cash session | Open/close interval with opening float, payment/refund ledger associations and a cash count. |
| Payment / refund | Separate immutable ledger records. A refund is a full reversal of a specific active payment, not a deletion. |
| Expected cash | Opening float plus cash payments minus cash refunds recorded in a session. |
| Customer board | Second window with three groups (`READY`, `PREPARING`, `PENDING`), each limited and newest first; it shows token and state only and is not the source of order state. |
| Audit / history | Persisted record of relevant state changes or confirmations; the seeded actor is not evidence of which real person acted. |

## Scope and limitations

In MVP: local POS, menu, tokens, order/kitchen workflow, printer, ready display and audio, cash/manual digital payments, full refunds, reporting/CSV and local backup/restore. Out of MVP: login/multi-user, multiple devices/LAN, multi-branch UI, cloud sync, payment integrations or verification, partial payments/refunds, discounts, tax and PDF reports. Branch IDs, users and service interfaces provide extension points only; they do not enable these features now.

The source specifies target-machine performance and failure expectations, not measured results. There is no application implementation, running database or verified hardware in this workspace. See [testing and build](testing-and-build.md) for proposed verification and [requirements traceability](requirements-traceability.md) for source-to-test mapping.