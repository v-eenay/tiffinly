# Tiffinly technical wiki

This is the implementation reference for the offline, single-computer school-canteen POS. The skeleton, menu management and cash sessions exist; the frontend is being finished first before the backend build order resumes, see the [frontend plan](frontend-plan.md).

## Start here

1. [System context](system-context.md): purpose, actors, boundaries, terminology and operating cycle.
2. [Use cases](use-cases.md): triggers, inputs, outcomes, alternate paths and an end-to-end example.
3. [Domain rules](domain.md): business days, orders, statuses, money, ledger and cash sessions.
4. [Data relationships](data-relationships.md): entities, cardinalities, ownership and date meanings.
5. [Open decisions and contradictions](open-decisions.md): blockers and assumptions that must not be silently implemented as policy.
6. [Requirements traceability](requirements-traceability.md) and [acceptance scenarios](acceptance-scenarios.md): source-to-verification mapping and concrete behavioral checks.

For implementation details, read [architecture](architecture.md), [service flows](service-flows.md) and [database](database.md).

## Feature references

- [Frontend plan](frontend-plan.md): screen inventory, demo state and the order the frontend is finished in.
- [Frontend completion plan](frontend-completion-plan.md): what is real, what still runs on sample data, and the packages that make every screen use the real services.
- [Customer board, live menu and kitchen states plan](customer-board-and-kitchen-plan.md): proposed design for a three-state customer board, live POS menu refresh and the full kitchen state set.
- [Design language](design.md): palette, typography, spacing, icons, components, UX rules and the per-screen checklist.
- [POS and screens](ui.md): cashier, kitchen, navigation, shortcuts and UI states.
- [Printer, audio and display](hardware.md): gateway contracts, queues, failure handling and recovery.
- [Reports and CSV](reports.md): definitions, date semantics and query hazards.
- [Settings, backup and operations](operations.md): defaults, startup, restore, failure handling and packaging.
- [Technology versions and distribution](technology-and-distribution.md): researched stable releases, compatibility and clean-machine installer requirements.
- [Scalability and capacity](scalability.md): single-computer growth, load testing and future multi-device limits.
- [Testing and implementation sequence](testing-and-build.md): test cases, fixtures, performance and build gates.
- [Source and technical references](references.md): traceability to the specification and primary documentation.

## How to use this wiki

The [source specification](../initial-tech-docs/Tiffinly%20Technical%20Specification.md) version 1.0 is the authority for product behavior, except where superseded by the user's later requirements for latest stable technology versions, a self-contained installer and scalability. Its PDF and Word counterparts are supplied in the same folder and have the same version and section structure. Statements attributed to the specification are source rules; implementation suggestions, worked examples and open questions are analysis, not new policy. A proposed test is not a passed test. When a rule is missing or contradictory, consult [open decisions](open-decisions.md) and ask before implementing the dependent behavior. Defaults explicitly decided in the source remain usable subject to the source's confirmation requirements.

Do not introduce login, multi-device/LAN, cloud sync, payment integrations, multi-branch UI, partial payments/refunds, discounts, tax, or PDF reporting into MVP. `branch_id`, the seeded user and service boundaries are forward-compatible foundations, not instructions to implement those future features.