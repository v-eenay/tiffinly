# Architecture and engineering constraints

Source of product requirements: [Tiffinly Technical Specification](../initial-tech-docs/Tiffinly%20Technical%20Specification.md), sections 1-4, 6, 13 and 16, subject to the later user requirements below. This wiki identifies unresolved issues rather than creating new business rules.

Later user requirements override the original version and deployment assumptions: use the latest stable versions, and distribute the app with its required application runtimes bundled. Verify compatibility and supported target platforms before pinning versions; no version selection or packaged app has been implemented yet.

## Runtime shape

Tiffinly is a single-computer, offline desktop POS for one school canteen. One JVM hosts the JavaFX UI and the Spring application context. SQLite is the local system of record. There is no HTTP service, login, cloud dependency, payment gateway, LAN, or second application for the customer display in the MVP. The three priorities are a fast cashier workflow, not losing committed orders, and correct money.

The app holds one exclusive operating-system lock on the data directory (`tiffinly.lock`) before Spring boots, so a second copy cannot share the database, backups, spool or devices. A second copy shows a blocking message and exits. The operating system releases the lock at process end, including after a crash.

Boot sequence in the specification: resolve the data directory; open the database and run Flyway; start Spring beans; run the integrity and recovery checks; show the main window; show the display window when a second screen is configured. `Application.init()` boots Spring and `Application.start()` creates JavaFX windows. FXML controllers, if FXML is selected, are resolved by Spring through `FXMLLoader.setControllerFactory(context::getBean)`. Close the Spring context and executors during application shutdown without blocking the JavaFX application thread on slow work.

## Technology choices

| Concern | Specified choice |
| --- | --- |
| Language | Latest stable Java release when versions are selected, subject to verified compatibility; this supersedes the source's LTS-only preference. Pin the exact tested version. |
| UI | JavaFX; consistently use either FXML or code-built views. |
| Application | Latest stable compatible Spring Boot, pinned; a modular monolith, not microservices. |
| Build | Single-module Maven project with package boundaries. |
| Storage | SQLite through xerial `sqlite-jdbc`, small HikariCP pool, Spring `JdbcTemplate` or `NamedParameterJdbcTemplate`; no JPA/Hibernate in MVP. |
| Schema | Flyway, append-only versioned migrations under `src/main/resources/db/migration`, named like `V001__init.sql`. |
| Identity and time | UUIDv7 generated in Java, stored as `TEXT`; offset ISO-8601 timestamps as `TEXT`; business dates as `YYYY-MM-DD`. |
| Tests | Latest stable compatible JUnit, AssertJ and ArchUnit, temporary file-backed SQLite for repository/service tests; TestFX only for smoke tests if compatibility is verified. |
| Distribution | `jlink` and `jpackage` native installer for each supported target OS/architecture, bundling the required application runtime and dependencies. No separate Java or database runtime install. |

The Java version alone does not settle the UUIDv7 implementation; verify the selected JDK API or choose and pin a suitable generator, and test its properties. Do not rely on UUID ordering as an unstated business rule. See [technology and distribution](technology-and-distribution.md) for version evidence and release gates.

## Package boundaries

Base package: `com.progyan.tiffinly`.

| Package | Responsibility |
| --- | --- |
| `common` | Configuration, exceptions, money, clock, ID generator, business-day calculation. |
| `menu` | Categories and items, availability, pricing, menu cache. |
| `orders` | Order creation orchestration, item snapshots, status rules and history. |
| `tokens` | Daily token allocation. |
| `payments` | Payment and refund ledger and payment status updates. |
| `cash` | Cash sessions and closing calculations. |
| `reports` | Read-only, branch-scoped report queries and exports. |
| `hardware.printer` | Gateway, formatter, encoder and durable print-job worker. |
| `hardware.audio` | Gateway and bounded announcement worker. |
| `hardware.display` | Ready-board state, events and display integration. |
| `settings` | Branch settings and defaults. |
| `backup` | Consistent backups, retention, validation and restore. |
| `audit` | Transactional audit writer. |
| `ui` | JavaFX views, controllers, UI models and presentation logic. |

UI code calls application service interfaces and renders results; it must not contain business rules or use repositories. Nothing depends on `ui` except the application entry point, which constructs the shell as the composition root. `orders` orchestrates creation using the `tokens`, `menu`, and `payments` interfaces. `payments` and `cash` access orders through the orders service interface, not its repository. Repositories are package-private to their owning module; SQL belongs in repository implementations, apart from the explicitly read-only report query classes. Hardware implementations are not imported by domain modules. Enforce the applicable dependency rules with ArchUnit.

## Execution and transaction boundaries

- JavaFX Application Thread: UI state and rendering only. Run database, file, printing and audio work on background executors; marshal UI updates back with `Platform.runLater` or appropriate JavaFX task handlers.
- Service transactions contain validation, persistence and required history/audit writes, not hardware calls, dialogs or waits for user input. A failed write rolls back its entire business operation.
- Publish domain events in the transaction and dispatch relevant listeners after commit using `@TransactionalEventListener(phase = AFTER_COMMIT)`. An event must never be treated as proof of durability before its transaction commits. Hardware errors cannot reverse committed business records.
- After-commit callbacks should enqueue bounded work and handle their own failures. A callback failure occurs after commit and must not be reported as a rolled-back order or trigger an automatic duplicate save. A process can die before an in-memory listener runs: persistent print jobs and startup board reconstruction are the recovery mechanisms, not the event itself.
- Use separate single-threaded printer and announcement workers. The persisted print-job record is the recovery source for printing; the audio queue is in memory and has different recovery semantics.
- Cache menu data in memory and invalidate it on every menu write. Do not make a UI cache the authority for order validation or historical prices.
- Short SQLite write transactions and a busy timeout are essential. One automatic service-layer retry is specified for `SQLITE_BUSY`; retry a whole rolled-back operation, not an arbitrary fragment or an already committed operation.

## Data and scope invariants

- Store and compute money as Java `long` and SQLite integer paisa; format NPR only at the UI/receipt boundary. No floating-point money, tax, discounts, partial payments or partial refunds.
- Persist each order's business date at creation and use it thereafter. Token numbers are unique per branch and business date; order and item history remains intact through menu changes.
- Never hard-delete orders, order items, payments, refunds, status history or audit records. Every order, payment, refund and cash-session state change must write history or audit in the same transaction.
- Hardware is downstream of commit. A printer, audio or display failure never deletes or rolls back an order or payment.
- One open cash session per branch is enforced by the database as well as application behavior. The single seeded user is an audit actor, not a login system.
- Treat migrations as append-only after commit. SQLite-specific SQL stays within the persistence/recovery boundary; a future PostgreSQL port will need new migrations.

## Development discipline

Implement one vertical step at a time in the specified build order, with behavior tests before calling it done. Do not invent missing business policy. Fail visibly and preserve committed data rather than masking failures. Keep hardware behind interfaces so the core application runs and can be tested without physical devices. See the specification's open items before starting the dependent steps.