# Database and persistence

The exact proposed `V001` DDL is in [specification section 6.3](../initial-tech-docs/Tiffinly%20Technical%20Specification.md#63-schema-v001); use that as the column-by-column starting point, subject to the blockers in [open decisions](open-decisions.md). Migrations live in `src/main/resources/db/migration` (`V001__init.sql`, `V002__category_available.sql`); later ones are appended. Do not copy a partial table description here as executable DDL.

## Connection setup

Each pooled connection must receive and verify the specified SQLite settings, outside any active transaction:

```sql
PRAGMA foreign_keys = ON;
PRAGMA journal_mode = WAL;
PRAGMA synchronous = NORMAL;
PRAGMA busy_timeout = 5000;
```

Pool size: 3-5. The specification suggests Hikari connection initialization or a custom data-source wrapper; verify all four settings actually apply on **each** physical connection, including new/replaced connections. Do not assume one initialization SQL string executes multiple statements with the selected JDBC driver. `foreign_keys` cannot be enabled in the middle of a transaction. `journal_mode=WAL` returns the resulting mode; verify `wal`, rather than treating statement execution as proof of success. Keep the active database on a local disk in the OS user data directory, e.g. `%APPDATA%/Tiffinly/`, with an injectable test path. Do not put an active WAL database on a network filesystem.

**Durability conflict:** `NORMAL` in WAL mode is consistent across power failure but a recently committed transaction can roll back after OS crash or power loss. An ordinary application process crash is a different failure. The specification also says never lose a saved order; decide whether that promise includes power loss. `FULL` adds a WAL sync at commit and provides stronger durability subject to OS/filesystem/hardware behavior; evaluate performance on the target machine and obtain a decision before changing the specified setting. See [SQLite synchronous documentation](https://www.sqlite.org/pragma.html#pragma_synchronous).

**Decided 2026-12-11:** the promise includes power loss. Every order that reports a successful save must still be there after a power cut, so the app uses `synchronous=FULL`. A 300-save benchmark on the development computer gave p95 5 ms, far below the 200 ms target; the target canteen computer still needs the same measurement before deployment.

**Version safety:** SQLite's [WAL documentation](https://www.sqlite.org/wal.html#the_wal_reset_bug) describes a rare corruption bug affecting WAL with multiple concurrent connections; it was fixed in 3.51.3 and later, with backports 3.44.6 and 3.50.7. The spec's minimum 3.35 for `RETURNING` is not sufficient. Pin an xerial driver whose embedded SQLite is known to include the fix, and verify `SELECT sqlite_version()` and the actual packaged native libraries. Recheck upstream advisories when selecting the version.

SQLite permits one writer at a time even in WAL mode. Keep transactions short, fully close cursors, and don't hold read transactions while awaiting UI or file operations; long readers can prevent checkpoint progress. Retry a complete operation only after a known rollback. Some `SQLITE_BUSY` conditions require restarting the transaction rather than retrying one SQL statement.

## Conventions and boundaries

- UUIDv7 primary keys stored as text; `business_date` is `YYYY-MM-DD`; timestamps are ISO-8601 with offset. Bind values as parameters. An offset timestamp string is not necessarily lexicographically chronological across varying offsets or variable precision; normalize consistently or compare parsed instants. See [reports](reports.md).
- Branch-specific data is filtered by branch, including tables without their own `branch_id`, via a branch-scoped parent join. An ID is not a substitute for authorization/branch scope. MVP has one seeded business, branch and user, but queries must retain the boundary.
- Enumerations are Java enums mirrored by SQL `CHECK`; booleans are integer 0/1 with checks. Mutable entities generally have creation/update times and ledger/history entities are append-only. The sample DDL has exceptions, so do not assume columns that are not actually defined.
- Migrations under `src/main/resources/db/migration` are append-only after commit. `V001` creates schema and seeds the single business, branch and default admin user. Settings defaults are supplied by code.
- No JPA. Repository implementations own SQL; module interfaces isolate dependencies. Reports have their own read-only query classes. Use parameter binding, not SQL interpolation of user values. Avoid `AUTOINCREMENT`, `INSERT OR REPLACE`, `rowid`, SQLite date functions in business queries and affinity-dependent logic. Backup and connection initialization necessarily use SQLite-specific operations.

## Schema map

| Table | Contents and key constraints |
| --- | --- |
| `businesses` | `id`, name, creation time. Seed one. |
| `branches` | `id`, business FK, name, creation time. Seed one. |
| `users` | `id`, branch FK, name, role `ADMIN`/`CASHIER`/`KITCHEN`, active flag, creation time. Seed one ADMIN; no authentication. |
| `categories` | Branch FK, name, sort order, availability and archive flags and timestamps; unique `(branch_id,name)`. |
| `menu_items` | Branch/category FKs, name, nonnegative price, availability/archive flags, sort order and timestamps; unique `(branch_id,name)`. |
| `daily_tokens` | Composite PK `(branch_id,business_date)` and `last_seq`. Counter rolls back with order creation. |
| `cash_sessions` | Branch and actor FKs, business date, opened/closed times, opening float, expected, counted, difference, note. Partial unique index permits only one `closed_at IS NULL` per branch. |
| `orders` | Branch/session/creator FKs; fixed date, positive token, order number, status, payment status, nonnegative total, note/cancel reason and timestamps. Unique `(branch_id,business_date,token_no)` and `(branch_id,order_no)`; indexed by branch/status, branch/date and creation time. |
| `order_items` | Order FK, optional menu item FK, historical item name, nonnegative unit price and line total, positive quantity. Indexed by order and menu item. |
| `order_status_history` | Order/actor FKs, nullable `from_status`, `to_status`, reason and changed time; indexed by order. |
| `payments` | Order/session/actor FKs, payment method, positive amount, optional reference, created time; indexed by order and session. Append-only. |
| `refunds` | Payment/order/session/actor FKs, method, positive amount, mandatory reason and created time; indexed by order and session. Append-only. |
| `print_jobs` | Order FK; kind `TOKEN`, `RECEIPT`, `REPRINT`; status `PENDING`, `PRINTING`, `DONE`, `FAILED`; attempts, error and timestamps. Indexed by status. |
| `audit_logs` | Branch/actor FKs, entity type/ID, action, details and created time. Indexed by entity and creation time. Append-only. |
| `settings` | Composite PK `(branch_id,key)`, string value and updated time. Defaults in code; device and application settings share this table. |

The full source DDL includes each nullability, check, FK and index; retain exact details unless a documented decision changes the design. Application invariants not fully enforced by this schema include item/branch consistency, refund's payment/order/method/amount agreement, single active payment, one refund per payment, session-open checks, ledger-cache consistency, valid status transitions, and relationship between line and order totals. Enforce transactionally and test. Foreign keys alone do not ensure that two referenced rows belong to the same branch.

## Atomic token allocation

In the order-creation transaction, on a fixed branch/date:

```sql
INSERT INTO daily_tokens (branch_id, business_date, last_seq)
VALUES (:branch, :date, 1)
ON CONFLICT (branch_id, business_date)
DO UPDATE SET last_seq = last_seq + 1
RETURNING last_seq;
```

Consume the returned result and close the statement. A returned number is not committed until the transaction commits; an error must roll back both counter and order. The order's unique token index is the backstop. Atomicity under contention and the read-before-write contradiction are covered in [service flows](service-flows.md). `ON CONFLICT` and `RETURNING` are extensions supported by both SQLite and PostgreSQL, not standard SQL. Pin a SQLite version supporting the statement and the WAL fix above.

## Integrity and migration verification

Startup specifies `PRAGMA integrity_check`, followed by recovery of print jobs and the ready board. A healthy full check returns one row `ok`; an error or any other output is not success. The source calls this check "quick", but `quick_check` is a different, faster pragma that omits some checks. Do not silently substitute it. `integrity_check` does not validate FKs; `foreign_key_check` is separate. Run checks away from the FX thread and define blocking recovery behavior for corrupt databases. **Decided 2026-12-11:** the full check runs before Spring and Flyway, after the instance lock and any staged restore. A damaged file stops startup with a blocking message and receives no backup; the window offers the checked snapshots in `<data dir>/backups` instead. Validate Flyway migration history/schema compatibility for restore; SQLite's internal `schema_version` is not the Flyway migration version.