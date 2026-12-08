# Tiffinly: Technical Specification

Version 1.0 · December 8, 2026 · Status: ready for implementation · Audience: the developer and the coding agent

## 1. What this is

Tiffinly is an offline desktop POS, order and token system for one school canteen, running on one computer. A cashier builds an order, the system saves it, assigns a daily token and prints it. Staff move the order through preparation. When it is ready the token shows on a second monitor and is announced by speaker. Payments are recorded manually. Daily cash is reconciled.

Stack: JavaFX, Spring Boot, SQLite, Flyway. Architecture: modular monolith, single process, single deployable.

Speed of the cashier workflow, never losing a saved order, and correct money are the three things that matter. Everything else is secondary.

## 2. Rules for the agent (non-negotiable)

1. Do not invent business rules. Rules are in section 5. If something is missing or listed in section 17, stop and ask.
2. Money is `long` paisa everywhere: Java, SQL, DTOs. Never `double`, `float` or `BigDecimal` for stored or computed amounts. Convert to "NPR 125.50" only at the display edge.
3. No business logic in JavaFX controllers. Controllers call application services and render results.
4. No hardware calls inside a database transaction. Save first, commit, then print or announce.
5. Hardware failure (printer, audio, display) never fails, rolls back or deletes an order or payment.
6. Never block the JavaFX Application Thread with database, printer, audio or file work.
7. Flyway migrations are append-only. Never edit a migration that has been committed. Add a new one.
8. No SQLite-specific SQL outside the repository layer. Prefer standard SQL (see section 6.5).
9. Never hard-delete orders, order items, payments, refunds, status history or audit rows.
10. Every state change on orders, payments, refunds and cash sessions writes history or an audit row in the same transaction.
11. Every feature ships with tests for its rules (section 14). A feature is not done without them.
12. Do not add multi-user, login, cloud, payment gateways, discounts or tax. They are out of scope (section 16).

## 3. Stack and conventions

| Item | Choice |
| --- | --- |
| Language | Java 21 or newer LTS. Pin one version at project start. |
| UI | JavaFX, FXML or code-built views (pick one and be consistent) |
| Backend | Spring Boot 3.x or newer stable, pinned |
| Build | Maven (single module project with package boundaries, see 4.2) |
| DB | SQLite via xerial `sqlite-jdbc`, HikariCP |
| Persistence | Spring `JdbcTemplate` / `NamedParameterJdbcTemplate`. No JPA/Hibernate in MVP. |
| Migrations | Flyway, files in `src/main/resources/db/migration`, `V001__init.sql` style |
| IDs | UUIDv7 generated in Java, stored as `TEXT` |
| Timestamps | ISO-8601 with offset, stored as `TEXT` |
| Dates | `business_date` stored as `TEXT` `YYYY-MM-DD` |
| Printing | ESC/POS bytes behind `PrinterGateway` |
| TTS | Behind `AnnouncementGateway` |
| Tests | JUnit 5, AssertJ, temp-file SQLite for repository and service tests, TestFX only for smoke tests |
| Packaging | `jlink` + `jpackage` native installer for the target OS |

Why JdbcTemplate: SQLite plus Hibernate needs a community dialect and careful tuning. JdbcTemplate gives direct control over transactions and SQL, and repository interfaces keep a later PostgreSQL move contained.

## 4. Architecture

### 4.1 Process model

One JVM. `Application.init()` boots the Spring context. `Application.start()` opens the JavaFX windows. JavaFX controllers are obtained from Spring (`fxmlLoader.setControllerFactory(context::getBean)`).

The UI calls application services directly, in-process. There is no HTTP between UI and backend in the MVP. Services are plain Spring beans with interfaces. If LAN or multi-device is added later, REST controllers are added on top of the same services without changing business logic.

Startup order: resolve data directory, open DB, run Flyway, start Spring beans, run integrity check (4.5), show main window, show the display window if a second screen is configured.

### 4.2 Package layout

```text
com.progyan.tiffinly
├── TiffinlyApplication            (main, FX + Spring bootstrap)
├── common                         (config, exceptions, Money, Clock, IdGenerator, BusinessDay)
├── menu                           (service, repository, model)
├── orders                         (service, repository, model, status rules)
├── tokens                         (token allocation)
├── payments                       (payments, refunds)
├── cash                           (cash sessions, closing)
├── reports                        (read-only queries)
├── hardware
│   ├── printer                    (PrinterGateway, print queue, receipt formatter)
│   ├── audio                      (AnnouncementGateway, announcement queue)
│   └── display                    (ready-board state, events)
├── settings
├── backup
├── audit                          (audit log writer)
└── ui                             (JavaFX only: views, controllers, view models)
```

### 4.3 Dependency rules

- `ui` depends on service interfaces only. Nothing depends on `ui`.
- `orders` is the orchestrator for order creation: it calls `tokens`, `menu` (read) and `payments` through their service interfaces.
- `payments` and `cash` may read orders by ID through `orders` service interface, never through its repository.
- `reports` reads the database directly with its own query classes and writes nothing.
- `hardware` is called by event or by service after commit. Domain modules never import hardware implementations.
- Cross-module access is by service interface only. Repositories are package-private to their module.
- Enforce with an ArchUnit test.

### 4.4 Threading

- JavaFX thread: rendering and input only.
- Service calls from UI run on a background executor (`javafx.concurrent.Task`) and publish results back with `Platform.runLater`.
- Printing and audio each have their own single-thread executor and in-memory queue, so jobs run in order and never touch the UI thread.
- Domain events (`OrderCreated`, `OrderStatusChanged`, `PaymentRecorded`) are published with `@TransactionalEventListener(phase = AFTER_COMMIT)`. Hardware and display listeners subscribe to these, so they only fire for committed data.
- Menu data is cached in memory and invalidated on any menu write.

### 4.5 Startup integrity check

On start: `PRAGMA integrity_check` (quick), then re-queue any `print_jobs` with status `PENDING` or `PRINTING` from a previous run, and rebuild the ready-board from orders in status `READY`. Show a blocking error if the DB is corrupt and offer restore from backup.

## 5. Domain rules

### 5.1 Business day

- `business_date` is computed once when an order is created, using local time and a configurable `business_day_cutoff` (default `00:00`). Before the cutoff, the previous date applies.
- The stored `business_date` never changes afterwards, regardless of settings changes.
- Cash sessions and tokens use the same `business_date` logic.

### 5.2 Tokens and order numbers

- Token = daily sequence number per (branch, business\_date), starting at 1.
- Display format: zero-padded to 3 digits (`001`). If it exceeds 999, it simply prints with more digits (`1000`). Padding is presentation only. Store the integer.
- Order number (`order_no`) = `ORD-YYYYMMDD-NNNNN` using the business date and the same sequence, zero-padded to 5. It is a display label. The real unique identity is the UUID `orders.id`.
- Tokens are never reused or reassigned within a business day, including for cancelled orders.
- Allocation happens inside the order-creation transaction (section 7.1).

### 5.3 Order status

Statuses: `PENDING`, `PREPARING`, `READY`, `COMPLETED`, `CANCELLED`.

Allowed transitions:

| From | To | Notes |
| --- | --- | --- |
| PENDING | PREPARING, READY, CANCELLED | `PENDING→READY` allowed for single-operator speed |
| PREPARING | READY, PENDING, CANCELLED | `→PENDING` for mistaken start |
| READY | COMPLETED, PREPARING, CANCELLED | `→PREPARING` for mistaken ready. Hides token from display. |
| COMPLETED | none | terminal |
| CANCELLED | none | terminal |

- Every transition writes `order_status_history` with from, to, reason (required for CANCELLED) and time.
- Transitions use a guarded update: `UPDATE orders SET status = :to ... WHERE id = :id AND status = :from`. Zero rows updated means the state changed underneath you: reject with a clear error.
- Transition to `READY` triggers the display update and announcement after commit.
- `READY→PREPARING` and `READY→CANCELLED` remove the token from the display.
- Completing an order with `payment_status = UNPAID` requires explicit confirmation in the UI. The confirmation is logged in audit.

### 5.4 Payment

- Methods: `CASH`, `FONEPAY`, `ESEWA`, `KHALTI`.
- Order `payment_status`: `UNPAID`, `PAID`, `REFUNDED`. It is independent of order status.
- MVP: no partial payments. A payment amount must equal the order total. The `payments` table is a ledger and can hold many rows, so partial payments can be added later without a schema change.
- Unpaid orders are allowed (they can be prepared and paid later).
- Digital payments: staff verify manually, then record method and an optional reference string.
- Payments are linked to the open cash session. They are never deleted or edited. Mistakes are corrected by refund and re-payment.
- `orders.payment_status` is a cached value updated in the same transaction as the payment or refund. It must always agree with the ledger (tested).

### 5.5 Cancellation

- Allowed from `PENDING`, `PREPARING`, `READY` with a mandatory reason. Not allowed from `COMPLETED`.
- Cancellation never touches payment records.
- If the order is `PAID`, the UI prompts staff to record a refund right after. The refund is a separate explicit action, never automatic.
- A cancelled-and-paid order with no refund shows in the daily close as a flagged item.

### 5.6 Refunds

- Full refund only in MVP. Refund amount = the payment amount.
- Refund requires a reason and uses the original payment method.
- Allowed for any `PAID` order, cancelled or not. Sets `payment_status = REFUNDED`.
- A refunded order can be paid again (new payment row). History is preserved.
- A cash refund reduces expected cash in the session where it is recorded.

### 5.7 Cash sessions and closing

- One open cash session per branch at a time. It is tied to a `business_date`.
- Opening: record opening float in paisa.
- Orders can only be created while a session is open. If none is open, the UI forces the open dialog.
- Closing: staff enter counted cash. System computes `expected = opening_float + cash payments in session − cash refunds in session`. `difference = counted − expected`. Both are stored with an optional note.
- A closed session is immutable. If a mistake is found, add an audit-logged adjustment note on the next session or a correction row. Never edit the closed row.
- Closing with orders still in `PENDING`, `PREPARING` or `READY` shows a warning but is allowed.
- Anyone using the app can close (single account). Record `closed_by` as the seeded default user.

### 5.8 Menu

- Categories and items can be created, edited, ordered and set unavailable.
- Items are archived, never deleted (order items reference them).
- Unavailable or archived items cannot be added to new orders.
- Price edits affect only new orders. `order_items` hold snapshots.

### 5.9 Money

- All amounts are `long` paisa. NPR 125.50 = `12550`.
- Order total = sum of `unit_price_paisa × quantity` over items. No tax, no discounts in MVP.
- Display format: `NPR 125.50`. Whole amounts may display as `NPR 125`.
- All money columns have `CHECK (>= 0)` or `> 0` as appropriate.

## 6. Database

### 6.1 Conventions

- Primary keys: UUIDv7 as `TEXT`.
- `branch_id` on tenant-scoped tables from day one. A single default business and branch is seeded by `V001`. All queries filter by branch.
- Booleans: `INTEGER` 0/1 with `CHECK`.
- Enumerations: `TEXT` with `CHECK (col IN (...))`, mirrored by Java enums.
- `created_at` and `updated_at` on mutable tables, `created_at` only on append-only tables.
- Foreign keys always declared.

### 6.2 SQLite configuration

Set on every connection (Hikari `connection-init-sql` or a custom `DataSource` wrapper):

```sql
PRAGMA foreign_keys = ON;
PRAGMA journal_mode = WAL;
PRAGMA synchronous = NORMAL;
PRAGMA busy_timeout = 5000;
```

- Hikari pool: small (3 to 5). All writes are short.
- Write transactions must not wait on user input, hardware or network.
- Put the first write statement early in a write transaction (the token upsert does this for orders) to avoid read-to-write lock upgrade failures.
- The database lives in the OS user data directory (for example `%APPDATA%/Tiffinly/` on Windows), not next to the jar. Path is configurable for tests.

### 6.3 Schema (V001)

```sql
CREATE TABLE businesses (
  id TEXT PRIMARY KEY,
  name TEXT NOT NULL,
  created_at TEXT NOT NULL
);

CREATE TABLE branches (
  id TEXT PRIMARY KEY,
  business_id TEXT NOT NULL REFERENCES businesses(id),
  name TEXT NOT NULL,
  created_at TEXT NOT NULL
);

CREATE TABLE users (
  id TEXT PRIMARY KEY,
  branch_id TEXT NOT NULL REFERENCES branches(id),
  name TEXT NOT NULL,
  role TEXT NOT NULL CHECK (role IN ('ADMIN','CASHIER','KITCHEN')),
  active INTEGER NOT NULL DEFAULT 1 CHECK (active IN (0,1)),
  created_at TEXT NOT NULL
);
-- MVP: one seeded ADMIN user, no login. Used as actor id in history and audit.

CREATE TABLE categories (
  id TEXT PRIMARY KEY,
  branch_id TEXT NOT NULL REFERENCES branches(id),
  name TEXT NOT NULL,
  sort_order INTEGER NOT NULL DEFAULT 0,
  archived INTEGER NOT NULL DEFAULT 0 CHECK (archived IN (0,1)),
  created_at TEXT NOT NULL,
  updated_at TEXT NOT NULL,
  UNIQUE (branch_id, name)
);

CREATE TABLE menu_items (
  id TEXT PRIMARY KEY,
  branch_id TEXT NOT NULL REFERENCES branches(id),
  category_id TEXT NOT NULL REFERENCES categories(id),
  name TEXT NOT NULL,
  price_paisa INTEGER NOT NULL CHECK (price_paisa >= 0),
  available INTEGER NOT NULL DEFAULT 1 CHECK (available IN (0,1)),
  archived INTEGER NOT NULL DEFAULT 0 CHECK (archived IN (0,1)),
  sort_order INTEGER NOT NULL DEFAULT 0,
  created_at TEXT NOT NULL,
  updated_at TEXT NOT NULL,
  UNIQUE (branch_id, name)
);

CREATE TABLE daily_tokens (
  branch_id TEXT NOT NULL REFERENCES branches(id),
  business_date TEXT NOT NULL,
  last_seq INTEGER NOT NULL,
  PRIMARY KEY (branch_id, business_date)
);

CREATE TABLE cash_sessions (
  id TEXT PRIMARY KEY,
  branch_id TEXT NOT NULL REFERENCES branches(id),
  business_date TEXT NOT NULL,
  opened_at TEXT NOT NULL,
  opened_by TEXT NOT NULL REFERENCES users(id),
  opening_float_paisa INTEGER NOT NULL CHECK (opening_float_paisa >= 0),
  closed_at TEXT,
  closed_by TEXT REFERENCES users(id),
  expected_cash_paisa INTEGER,
  counted_cash_paisa INTEGER CHECK (counted_cash_paisa IS NULL OR counted_cash_paisa >= 0),
  difference_paisa INTEGER,
  note TEXT
);
CREATE UNIQUE INDEX ux_cash_sessions_one_open
  ON cash_sessions(branch_id) WHERE closed_at IS NULL;

CREATE TABLE orders (
  id TEXT PRIMARY KEY,
  branch_id TEXT NOT NULL REFERENCES branches(id),
  business_date TEXT NOT NULL,
  token_no INTEGER NOT NULL CHECK (token_no > 0),
  order_no TEXT NOT NULL,
  status TEXT NOT NULL CHECK (status IN ('PENDING','PREPARING','READY','COMPLETED','CANCELLED')),
  payment_status TEXT NOT NULL CHECK (payment_status IN ('UNPAID','PAID','REFUNDED')),
  total_paisa INTEGER NOT NULL CHECK (total_paisa >= 0),
  note TEXT,
  cancel_reason TEXT,
  cash_session_id TEXT NOT NULL REFERENCES cash_sessions(id),
  created_by TEXT NOT NULL REFERENCES users(id),
  created_at TEXT NOT NULL,
  updated_at TEXT NOT NULL,
  ready_at TEXT,
  completed_at TEXT,
  UNIQUE (branch_id, business_date, token_no),
  UNIQUE (branch_id, order_no)
);
CREATE INDEX ix_orders_status ON orders(branch_id, status);
CREATE INDEX ix_orders_date ON orders(branch_id, business_date);
CREATE INDEX ix_orders_created ON orders(created_at);

CREATE TABLE order_items (
  id TEXT PRIMARY KEY,
  order_id TEXT NOT NULL REFERENCES orders(id),
  menu_item_id TEXT REFERENCES menu_items(id),
  item_name TEXT NOT NULL,
  unit_price_paisa INTEGER NOT NULL CHECK (unit_price_paisa >= 0),
  quantity INTEGER NOT NULL CHECK (quantity > 0),
  line_total_paisa INTEGER NOT NULL CHECK (line_total_paisa >= 0)
);
CREATE INDEX ix_order_items_order ON order_items(order_id);
CREATE INDEX ix_order_items_menu ON order_items(menu_item_id);

CREATE TABLE order_status_history (
  id TEXT PRIMARY KEY,
  order_id TEXT NOT NULL REFERENCES orders(id),
  from_status TEXT,
  to_status TEXT NOT NULL,
  reason TEXT,
  changed_by TEXT NOT NULL REFERENCES users(id),
  changed_at TEXT NOT NULL
);
CREATE INDEX ix_osh_order ON order_status_history(order_id);

CREATE TABLE payments (
  id TEXT PRIMARY KEY,
  order_id TEXT NOT NULL REFERENCES orders(id),
  cash_session_id TEXT NOT NULL REFERENCES cash_sessions(id),
  method TEXT NOT NULL CHECK (method IN ('CASH','FONEPAY','ESEWA','KHALTI')),
  amount_paisa INTEGER NOT NULL CHECK (amount_paisa > 0),
  reference TEXT,
  created_by TEXT NOT NULL REFERENCES users(id),
  created_at TEXT NOT NULL
);
CREATE INDEX ix_payments_order ON payments(order_id);
CREATE INDEX ix_payments_session ON payments(cash_session_id);

CREATE TABLE refunds (
  id TEXT PRIMARY KEY,
  payment_id TEXT NOT NULL REFERENCES payments(id),
  order_id TEXT NOT NULL REFERENCES orders(id),
  cash_session_id TEXT NOT NULL REFERENCES cash_sessions(id),
  method TEXT NOT NULL CHECK (method IN ('CASH','FONEPAY','ESEWA','KHALTI')),
  amount_paisa INTEGER NOT NULL CHECK (amount_paisa > 0),
  reason TEXT NOT NULL,
  created_by TEXT NOT NULL REFERENCES users(id),
  created_at TEXT NOT NULL
);
CREATE INDEX ix_refunds_order ON refunds(order_id);
CREATE INDEX ix_refunds_session ON refunds(cash_session_id);

CREATE TABLE print_jobs (
  id TEXT PRIMARY KEY,
  order_id TEXT NOT NULL REFERENCES orders(id),
  kind TEXT NOT NULL CHECK (kind IN ('TOKEN','RECEIPT','REPRINT')),
  status TEXT NOT NULL CHECK (status IN ('PENDING','PRINTING','DONE','FAILED')),
  attempts INTEGER NOT NULL DEFAULT 0,
  last_error TEXT,
  created_at TEXT NOT NULL,
  updated_at TEXT NOT NULL
);
CREATE INDEX ix_print_jobs_status ON print_jobs(status);

CREATE TABLE audit_logs (
  id TEXT PRIMARY KEY,
  branch_id TEXT NOT NULL REFERENCES branches(id),
  entity_type TEXT NOT NULL,
  entity_id TEXT NOT NULL,
  action TEXT NOT NULL,
  details TEXT,
  actor_id TEXT NOT NULL REFERENCES users(id),
  created_at TEXT NOT NULL
);
CREATE INDEX ix_audit_entity ON audit_logs(entity_type, entity_id);
CREATE INDEX ix_audit_created ON audit_logs(created_at);

CREATE TABLE settings (
  branch_id TEXT NOT NULL REFERENCES branches(id),
  key TEXT NOT NULL,
  value TEXT NOT NULL,
  updated_at TEXT NOT NULL,
  PRIMARY KEY (branch_id, key)
);
```

`settings` replaces the separate `device_settings` table. It holds device and app settings as key/value pairs (section 11).

### 6.4 Token allocation

Runs as the first statement of the order-creation transaction:

```sql
INSERT INTO daily_tokens (branch_id, business_date, last_seq)
VALUES (:branch, :date, 1)
ON CONFLICT (branch_id, business_date)
DO UPDATE SET last_seq = last_seq + 1
RETURNING last_seq;
```

This is one atomic statement, valid in SQLite 3.35+ and PostgreSQL. Because it shares the transaction with the order insert, a rollback also rolls the counter back, so no gaps appear from failed saves and no duplicates appear after a crash or restart. The `UNIQUE (branch_id, business_date, token_no)` constraint is the backstop.

### 6.5 Portability

- Repositories are interfaces. SQL lives only in implementations.
- Avoid: `AUTOINCREMENT`, `INSERT OR REPLACE`, `PRAGMA` outside connection setup, `rowid` tricks, type-affinity dependence, `strftime` in business queries (compute date ranges in Java and pass parameters).
- A PostgreSQL migration is a future project. Expect to rewrite migrations, not reuse them unchanged.

## 7. Core flows

### 7.1 Create order

`OrderService.createOrder(CreateOrderCommand)`, one transaction:

1. Require an open cash session, else fail with `NO_OPEN_CASH_SESSION`.
2. Load requested items from `menu` (read). Reject unavailable, archived or unknown items. Reject empty orders and quantity ≤ 0.
3. Compute `business_date` (5.1).
4. Allocate token (6.4).
5. Build `order_no`. Snapshot item name and unit price into `order_items`. Compute line totals and the order total.
6. Insert `orders` (status `PENDING`, payment `UNPAID`), `order_items`, first `order_status_history` row.
7. If a payment was supplied with the command (method chosen at checkout), insert the payment in the same transaction and set `payment_status = PAID`. Payment amount is always the order total.
8. Insert a `print_jobs` row (`TOKEN` or `RECEIPT` per setting) with status `PENDING`.
9. Commit. Publish `OrderCreated` after commit.

After commit, the print listener picks up the job. Printing never blocks the response to the cashier.

### 7.2 Change status

`OrderService.changeStatus(orderId, to, reason)`: validate against 5.3, guarded update, history row, audit row for cancellation, set `ready_at` or `completed_at` where relevant. After commit, publish `OrderStatusChanged`. On `READY`, the display and announcement listeners react.

### 7.3 Record payment

`PaymentService.record(orderId, method, reference)`: order must not be `CANCELLED`, `payment_status` must be `UNPAID` or `REFUNDED`, open cash session required, amount = order total. Insert payment, update `payment_status`, audit row.

### 7.4 Refund

`PaymentService.refund(orderId, reason)`: order `payment_status` must be `PAID`. Find the active payment, insert refund row with the original method and amount, set `payment_status = REFUNDED`, audit row.

### 7.5 Open and close cash session

Open: fail if one is already open. Close: compute expected, store counted, difference and note, set closed fields, audit row. After closing, the next order creation prompts to open a new session.

## 8. Hardware

### 8.1 Printer

- Target: 80mm ESC/POS thermal printer. Exact model and connection (USB, serial, network, or OS-installed raw printer) are undecided (section 17). Put all of it behind:

```java
interface PrinterGateway {
  void print(ReceiptDocument doc) throws PrinterException;
  PrinterStatus status();
}
```

- `ReceiptFormatter` converts an order into a `ReceiptDocument` (lines, alignment, size). A separate encoder turns that into ESC/POS bytes. Formatting is tested without a printer.
- Print queue: single worker thread. Each job updates its `print_jobs` row (`PRINTING`, then `DONE` or `FAILED` with error). Auto-retry up to 3 times with short delay, then stay `FAILED`.
- The UI shows a persistent indicator when any job is `FAILED` and a per-order Reprint action. Reprint creates a new `REPRINT` job.
- Receipt content (default, `TOKEN` mode is just the token block):
  - Header: canteen name
  - Token, large and centered
  - Order no, date and time
  - Items: name, qty, line total
  - Total, payment method, payment status
  - Footer line (configurable)
- Provide a `NoopPrinterGateway` and a `FilePrinterGateway` (writes the ESC/POS bytes or text to a file) for development and tests.

### 8.2 Audio

```java
interface AnnouncementGateway {
  void speak(String text) throws AudioException;
}
```

- Announcement text: `"Token number %s is ready."` with digits spoken individually or as a number (setting, default individual digits to avoid ambiguity).
- Single worker thread with a bounded queue. A new announcement never overlaps a running one. Drop-oldest policy if the queue exceeds 20.
- "Repeat" button re-queues the last announcement for a given token.
- Failures are logged and shown as a small non-blocking warning. They never affect order data.
- Implementation (undecided, section 17): OS-native TTS via a process call (Windows SAPI through PowerShell, `espeak-ng` on Linux), or pre-recorded number clips played with JavaFX `AudioClip`. Pre-recorded clips are the most predictable offline option. Build the gateway so the choice is swappable.

### 8.3 Ready-token display

- A second JavaFX `Stage`, undecorated, full-screen, placed on the second screen found via `Screen.getScreens()`. Selected screen is stored in settings. If only one screen exists, the window is hidden and a menu action opens it windowed for testing.
- Backed by an observable `ReadyBoardState` fed by `OrderStatusChanged` events and rebuilt from DB at startup (4.5).
- Behavior:
  - Shows tokens whose order is `READY`, newest first, up to a configurable maximum (default 12). Overflow is hidden, oldest first.
  - A token that just became ready is highlighted for 10 seconds, then shown normally.
  - On `COMPLETED`, `CANCELLED`, or back to `PREPARING`, the token is removed immediately.
  - Large text, high contrast, readable from the far end of the canteen.
  - Works with no internet and no assets from remote hosts.
- It is a window of the same app and process. No separate application.

## 9. UI specification

Design for one fast operator. Fewest screens, fewest clicks, keyboard first.

### 9.1 Screens

| Screen | Purpose |
| --- | --- |
| POS (default) | Build and save orders. Always one key away. |
| Orders | Active orders list, status filter, search by token or order number, status actions, cancel, pay, refund, reprint. |
| Kitchen | Pending and preparing orders as large cards with items and quantities. Mark preparing or ready. |
| Cash | Open and close session, session summary. |
| Reports | Section 10. |
| Menu | Categories and items CRUD, availability toggle. |
| Settings | Section 11. Also backup and restore. |

All live in one main window with a navigation rail. Kitchen and Orders may also be shown side by side later.

### 9.2 POS layout and behavior

- Left: category tabs and item grid (large touch- and mouse-friendly buttons). Right: current order lines with qty, line total, order total.
- Click or select-and-type adds an item. `+` and `−` change quantity. Typing digits sets quantity for the selected line.
- Unavailable items are visible but disabled.
- The Save button reads the selected payment mode: `Unpaid`, `Cash`, `Fonepay`, `eSewa`, `Khalti`. Default payment mode is a setting (default `Cash`).
- The summary is always visible, so no separate confirmation screen is needed. Saving takes one action.
- After save: show the token big for 2 seconds, clear the cart, ready for the next order.

### 9.3 Shortcuts (defaults)

| Key | Action |
| --- | --- |
| `Ctrl+Enter` | Save order with the selected payment mode |
| `F1` to `F5` | Select payment mode (Unpaid, Cash, Fonepay, eSewa, Khalti) |
| `Esc` | Clear current cart (confirm if non-empty) |
| `Ctrl+1` to `Ctrl+7` | Switch screens |
| `Ctrl+F` | Focus order search |
| `Ctrl+P` | Reprint selected order |
| `Ctrl+R` | Repeat announcement for selected ready order |
| `1` to `9` (POS) | Quick-add first nine items of the active category |

## 10. Reports

All reports are read-only SQL in `reports`, parameterized by branch and date range. Definitions:

- **Gross sales**: sum of `payments.amount_paisa` with `created_at` in range.
- **Refunds**: sum of `refunds.amount_paisa` in range.
- **Net revenue** = gross sales − refunds. Revenue is by payment date, not order date.
- **Daily and monthly revenue**: net revenue grouped by day or month, using the business date of the linked cash session.
- **Orders count**: orders by `business_date`, split by status. Cancelled orders are counted separately and excluded from item sales.
- **Item-wise sales**: from `order_items` of non-cancelled orders, grouped by `item_name`, with quantity and total.
- **Payment-method breakdown**: payments minus refunds by method.
- **Paid vs unpaid**: counts and totals by `payment_status` for non-cancelled orders.
- **Cancelled orders**: list with reason, token, total, payment and refund state.
- **Refund records**: list with order, amount, method, reason, time.
- **Daily cash close report**: opening float, cash in, cash refunds, expected, counted, difference, flagged cancelled-and-paid orders with no refund.

Export: CSV for every report. No PDF in MVP.

## 11. Settings

Stored in `settings` (key, value). Defaults seeded in code, not required in DB.

| Key | Default |
| --- | --- |
| `business_name` | `Tiffinly Canteen` |
| `business_day_cutoff` | `00:00` |
| `receipt_mode` | `DETAILED` (`TOKEN_ONLY` or `DETAILED`) |
| `receipt_footer` | empty |
| `default_payment_mode` | `CASH` |
| `printer_type` / `printer_address` | unset |
| `print_auto` | `true` |
| `announce_auto` | `true` |
| `announce_digit_mode` | `DIGITS` (`DIGITS` or `NUMBER`) |
| `audio_volume` | `80` |
| `display_screen_index` | `1` |
| `display_max_tokens` | `12` |
| `backup_dir` | `<data dir>/backups` |
| `backup_keep` | `30` |

There is a "Test print", "Test announcement" and "Test display" button in Settings.

## 12. Backup and recovery

- Backups use `VACUUM INTO '<file>'` (consistent snapshot, safe while the app runs). Do not copy the live `.db` file with WAL active.
- File name: `tiffinly-YYYYMMDD-HHmmss.db`.
- Automatic backup: on app start, on cash session close, and on clean app exit. Manual "Backup now" button in Settings. Keep the newest `backup_keep` files, delete older automatic ones.
- Backup folder is configurable so it can point to a USB drive. A failed backup shows a warning and never blocks operation.
- Restore: pick a backup file in Settings. App validates it (`integrity_check`, schema version check), saves a safety copy of the current DB, replaces it, restarts.
- Crash recovery relies on SQLite WAL plus the startup checks in 4.5.

## 13. Errors and failure behavior

| Failure | Behavior |
| --- | --- |
| Printer offline or error | Order stays saved. Job marked `FAILED`. Warning indicator. Reprint available. |
| Audio failure | Logged. Warning shown. Order unaffected. Repeat available. |
| Second screen missing | Display window not shown. Warning in Settings. App fully usable. |
| DB write failure | Transaction rolls back. Cashier sees a clear error. Token counter rolls back with it. Nothing partial is kept. |
| `SQLITE_BUSY` | Handled by `busy_timeout`. One automatic retry at the service layer, then error. |
| App crash mid-order | Uncommitted data is lost, committed data is intact. Cashier restarts and re-enters the cart. |
| App crash after commit, before print | On restart, `PENDING` and `PRINTING` jobs are re-queued. |
| Illegal status change | Rejected with message naming the current status. |
| No open cash session | POS forces the open-session dialog. |
| Corrupt DB at startup | Blocking dialog, offer restore from latest backup. |

Logging: SLF4J with a rolling file in the data directory. Log hardware errors with stack traces. Never log secrets (none exist in MVP).

User-facing errors: short, plain, tell staff what to do next.

## 14. Testing

Must-have tests (automated unless noted):

- **Token uniqueness**: concurrent order creation from many threads produces gap-free, duplicate-free tokens for the day.
- **Token reset**: new business date starts at 1. Cutoff setting shifts the business date correctly. Date stored on the order never changes.
- **Restart safety**: close and reopen the DB, create more orders, no duplicate tokens.
- **Rollback**: failure after token allocation rolls the counter back.
- **Pricing snapshot**: change a menu price, old orders keep old name and price.
- **Money**: totals and cash expectation computed in paisa with no rounding drift. Ledger sum agrees with `payment_status` after any sequence of pay, refund, re-pay.
- **Status machine**: every allowed and every forbidden transition. Guarded update rejects stale state.
- **Cancellation**: requires reason, never alters payments.
- **Refund**: only on `PAID`, full amount, original method, lowers expected cash.
- **Cash close**: expected and difference are correct with mixed methods and refunds. Only one open session.
- **Unavailable items**: cannot be ordered.
- **Failure isolation**: a `PrinterGateway` or `AnnouncementGateway` that throws leaves the order intact and the job `FAILED`.
- **Startup**: pending print jobs re-queued, ready board rebuilt from DB.
- **Backup and restore**: backup of a live DB restores to an identical dataset.
- **Architecture**: ArchUnit rules from 4.3.
- **Report queries**: fixture data with known expected totals.
- **Manual, on target hardware**: lunch-rush simulation (300 orders in 30 minutes with bursts), printer unplugged mid-rush, second monitor unplugged, app killed with Task Manager, laptop sleep and wake.

Performance targets on the target machine: order save under 200 ms at the 95th percentile, menu screen load under 300 ms, UI never frozen during printing or announcing.

## 15. Build order

Each step is done only when its tests pass and it runs end to end.

1. **Skeleton**: Maven project, Spring + JavaFX bootstrap, data directory, SQLite config, Flyway `V001`, seeded business, branch and user, ArchUnit, logging.
2. **Menu**: repositories, service, Menu screen. Exit: create categories and items, toggle availability, archive.
3. **Cash session**: open, close, expected cash. Exit: open and close with correct numbers.
4. **Orders and tokens**: `createOrder`, token allocation, history, status transitions, order search. Exit: all token and status tests pass.
5. **Payments and refunds**: record, refund, cancel flow. Exit: ledger and `payment_status` tests pass.
6. **POS and Orders screens**: keyboard-first POS, Orders list, Kitchen view. Exit: full order-to-complete workflow without hardware.
7. **Reports**: all in section 10 with CSV export.
8. **Hardware**: printer gateway and formatter, print queue and reprint, audio gateway, display window. Exit: failure-isolation tests pass and real hardware works.
9. **Backup and restore, settings screen, startup checks.**
10. **Hardening**: rush simulation, crash tests, installer with `jpackage`, install on the canteen computer.

## 16. Scope

**In MVP**: POS, daily tokens, thermal printing, order statuses, kitchen view, ready display, audio announcements, menu management, cash and manual digital payments, refunds (full), daily and monthly reports, cash closing, local backup and restore.

**Out of MVP**: login and multiple users, multiple computers or LAN, multi-branch UI, payment gateways and dynamic QR, automatic payment verification, cloud sync, partial payments, partial refunds, discounts, tax, PDF reports.

**Kept possible for later** (do not build, but do not block): `branch_id` everywhere, `users` table, service interfaces that REST controllers can wrap, payments as a ledger, repository interfaces that allow a database swap.

## 17. Open items

Resolve these before the dependent step starts. Defaults in this document are decisions made so work can proceed. Change them here if they are wrong.

| Item | Needed before | Current assumption |
| --- | --- | --- |
| Exact printer model and connection type | Step 8 | Generic 80mm ESC/POS, abstracted behind `PrinterGateway` |
| Operating system of the canteen computer | Step 8 | Windows. Determines TTS and printer approach. |
| Audio approach: OS TTS or pre-recorded clips | Step 8 | Decide after testing on target machine. Pre-recorded clips preferred for reliability. |
| Language of announcements (English, Nepali, both) | Step 8 | English |
| Receipt layout sign-off | Step 8 | Detailed receipt as in 8.1 |
| Business day cutoff | Step 4 | Midnight, configurable |
| Whether unpaid orders are really needed | Step 5 | Allowed |
| Refund rules (who may refund, limits) | Step 5 | Anyone, full refund, reason required |
