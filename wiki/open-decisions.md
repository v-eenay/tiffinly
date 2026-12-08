# Open decisions and specification conflicts

Do not treat this page as a new set of product rules. The source says to ask when a business rule is missing. Defaults explicitly decided in the specification can be used until changed; contradictions affecting correctness need a decision or a tested technical resolution before the dependent work ships.

## Critical correctness gates

| Issue | Evidence and impact | Needed before |
| --- | --- | --- |
| Power-loss durability | Spec 6.2 selects WAL + `synchronous=NORMAL`, while the priority is never losing a saved order. SQLite documents that NORMAL can lose recently committed transactions on power/OS failure, though database consistency is preserved. Decide the required failure guarantee, test `FULL` against the 200 ms target and choose explicitly. | Skeleton / real deployment |
| SQLite WAL-reset bug | The proposed pool uses multiple connections in WAL mode. SQLite documents a rare corruption defect in older engines, fixed in 3.51.3+ and backported to 3.44.6/3.50.7. Pin and verify a fixed embedded SQLite build, not only JDBC artifact version. | Skeleton |
| First write versus earlier reads | Spec 6.4 says token upsert is the first transaction statement; 7.1 first reads session/menu. Deferred SQLite transactions may fail on read-to-write upgrade. Reorder into an atomic, tested write-first flow or deliberately configure a verified immediate transaction; revalidate business conditions in that transaction. | Orders/tokens |
| Zero total | Menu price and order total allow zero, but payment and refund amounts require `> 0`, and payment must equal total. Decide whether free orders are allowed and their payment/refund semantics; don't invent a fake positive amount. | Orders/payments |
| Cutoff versus open session | Sessions and orders each use the business-day rule; a session may remain open across cutoff and a new session cannot open until it closes. **Decided 2026-12-08 (session side):** a session keeps the business date captured at open; a close after the cutoff warns that the date has moved on but keeps that date and never forces closure. How orders/payments/refunds recorded after the cutoff are dated while the open session's date has rolled over is still open. | Orders/reports |
| Active payment and refund concurrency | Schema permits multiple payments and multiple refunds per payment; cached status alone is not a unique ledger constraint. Define and implement transactional selection/guarding, with race tests, without changing full-payment rules. | Payments |
| Re-payment after cancelled refund | Section 5.6 says a refunded order can be paid again, without excluding cancelled orders; section 7.3 says a payment requires an order that is not `CANCELLED`. Decide which rule governs a cancelled and refunded order before implementing that case. | Payments |
| Refund session | Refund rows require a session FK and cash expectation is session-based, but the refund flow does not explicitly require an open session. Decide whether it must and what happens when none is open. | Payments/cash |
| Negative expected cash | A session with a small opening float can refund an earlier session's cash payment, making `opening + cash in - cash refunds` negative. The example DDL permits negative `expected_cash_paisa`, but section 5.9 says money columns have nonnegative checks. **Decided 2026-12-08:** store `expected_cash_paisa` and `difference_paisa` signed, exactly as calculated, when the result is negative; the opening float and counted cash stay nonnegative. The formula is authoritative and the Cash screen shows the signed result. | Cash/refunds |
| Report date semantics | Gross/refund totals are filtered by `created_at`; daily/monthly grouping uses session `business_date`. Decide precisely whether each date-range selector means transaction instants or business dates, particularly for sessions crossing cutoff. | Reports |
| Timestamp text ordering | Offset ISO-8601 text can sort incorrectly by instant when offsets or fractional precision vary; SQL date functions are discouraged. Select a canonical serialization and interval convention, and test DST/offset boundaries. This is a technical design choice, not a new business date rule. | Skeleton/reports |
| Printing auto setting | Creation always inserts `PENDING` print job, but `print_auto` can be false. Decide whether auto-off means no job, a held/non-runnable job, or another design; do not allow startup recovery to print jobs deliberately suppressed by the setting. | Printing |
| Exactly-once physical printing | A crash after the printer receives bytes but before `DONE` can cause reprinting at startup. No transactional acknowledgement is specified or generally available. Decide how operators handle possible duplicates; retain order safety. | Printing |
| Restore from corruption | Startup demands a safety copy of current DB and offer restore even when corrupt. `VACUUM INTO` might fail on corrupt input; overwriting/deleting WAL files while connections remain open risks data loss. Define an offline preservation/replacement and fallback procedure before shipping restore. | Backup/restore |
| Integrity versus migrations | The source places Flyway before the integrity check, but startup must offer restore even if corruption prevents opening or migrating the DB. Define the bootstrap failure path so migration errors and corrupted databases do not bypass recovery or modify an unpreserved DB. | Skeleton / restore |
| Latest-version compatibility | The user requires the latest stable versions, but newer major versions and managed transitive dependencies may conflict. Test the latest releases together, including JUnit 6/TestFX and Flyway/SQLite. If any cannot be used together, report the exact incompatibility and obtain a decision; do not silently downgrade or claim compatibility. | Skeleton / each release |
| Supported installation targets | The user wants no separate runtime installation. Windows was assumed, but OS versions, CPU architectures and other supported operating systems are not confirmed. Define and clean-machine test a separate self-contained package for each supported target; confirm the printer model and whether its OS driver is already available. | Packaging / hardware |
| Scalability target | Clarify expected active registers, sites, peak transactions, data-retention horizon, target hardware and offline behavior. The current scope is one offline computer; simultaneous multi-device or multi-branch operation requires an explicitly approved architecture/scope change. | Capacity planning / before expanding scope |

## Additional behavior needing clarification

| Issue | Question |
| --- | --- |
| Cash correction | Closed sessions are immutable, but the proposed next-session note or correction row has no complete schema, authorization, report effect or workflow. Which approach is intended? Not implemented in the cash-session slice; closes are final for now. |
| Unpaid completion | `UNPAID` explicitly requires confirmation; does `REFUNDED` also need confirmation? Do not extend policy without a decision. |
| Category availability | **Decided 2026-12-08:** availability is distinct from archive for categories, as for items. `V002` adds `categories.available`; `available = 0` keeps the row but hides the category and its items from new orders, `archived = 1` retires it. |
| Item archives | **Decided 2026-12-08:** archiving a category archives its unarchived items in the same transaction; unarchiving the category does not restore them. Management hides archived rows behind a "Show archived" toggle with an Unarchive action, so archive stays reversible. The POS hides the tab of an unavailable or archived category. |
| POS quantity keys | **Decided 2026-12-08:** with a cart line selected, digits build that line's quantity (backspace clears it, `Esc` deselects); with no line selected, `1`-`9` quick-add the first nine items of the active category. Digits accumulate while the operator keeps typing; a lone `0` on a selected line clears the quantity. |
| Status timestamps | On `READY -> PREPARING -> READY`, should `ready_at` be cleared and replaced, and which transition determines ready-board order? Is the 10-second highlight restored after restart? |
| Tokens spanning business dates | A previous day's order may remain active after close, while the next day's sequence restarts at `001`. If both are ready, the display, spoken token, token-only search and repeat action can be ambiguous. Decide how staff and customers distinguish them without silently changing token rules. |
| Order notes | Order notes exist in the schema; specify whether POS/kitchen/receipt show or edit them and at what stages. |
| Reprint content | `REPRINT` does not record original token-only versus detailed format or a receipt snapshot. Specify which content and payment state a later reprint should show. |
| Printer retry counts | "Auto-retry up to 3 times" can mean three total attempts or one initial attempt plus three retries. Specify delay and crash interaction. |
| Print format mapping | Map setting `TOKEN_ONLY`/`DETAILED` to `TOKEN`/`RECEIPT` job kinds; specify what happens if settings change between save and job execution. |
| Audio overflow | Define repeat behavior if the selected token is no longer ready, and what the operator sees when an old queue entry is dropped. |
| Screen selection | **Decided 2026-12-08:** the ready board opens full-screen on the configured second monitor; with only one monitor it opens as a resizable window on the available screen, and Settings warns when the configured screen is missing. The board never blocks POS. |
| Cancellation flag scope | Define whether the daily close flags by order's original session, payment session, cancellation date, or another basis, especially for cross-session payments and refunds. |
| Reports | Item-wise sales are based on non-cancelled order items, not payments; decide date-range basis and historical treatment if an order is cancelled later. Define paid/unpaid grouping treatment of `REFUNDED`. The frontend pass shows demo figures behind these selectors and decides nothing here. |
| Backup retention | The filename has only second precision and does not encode automatic/manual; choose collision-safe naming and a reliable way to distinguish automatic backups before pruning. Define whether startup restore chooses latest valid backup. |
| Concurrent app instances | Single computer/process is assumed, but no instance lock is specified. Decide how to prevent two app instances sharing the same database and hardware. |
| Interface language | **Decided 2026-12-08:** English is the default; Nepali is the second language. The rail switch and the Settings control both change it immediately, and the choice is stored as a branch setting. Nepali currently relies on operating-system fonts; bundling Devanagari assets is a packaging decision for the installer step. |
| Sample data in views | **Decided 2026-12-08:** one shared demo store backs the unbuilt order screens and carries a "Demo data" chip. It is written to a local file under the data directory, never to the business database, and is deleted when the real services land; a Settings action resets it. See [frontend plan](frontend-plan.md). |
| Placeholder views | **Decided 2026-12-08:** the frontend pass removes placeholders from all seven screens. A screen is either backed by a real service or by the clearly marked demo store, and actions that need unbuilt hardware or persistence are disabled with a visible reason rather than silently doing nothing. |

## Source specification's deployment decisions

| Decision | Needed before | Spec's current assumption |
| --- | --- | --- |
| Printer model/connection | Hardware step | Generic 80mm ESC/POS behind gateway. |
| Canteen computer OS | Hardware step | Windows; determines TTS and printer integration. |
| OS TTS or prerecorded clips | Hardware step | Decide on target machine; prerecorded preferred for reliability. |
| Announcement language | Hardware step | English. |
| Receipt sign-off | Hardware step | Detailed receipt per specification. |
| Business cutoff | Orders step | Midnight, configurable. |
| Are unpaid orders needed? | Payments step | Yes. |
| Refund authorization/limits | Payments step | Anyone; full refund with reason. |