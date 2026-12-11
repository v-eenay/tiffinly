# Settings, backup and operations

Source: specification sections 4.5 and 11-13. All slow database, filesystem and device operations run away from the JavaFX application thread. Settings are per branch in `settings` as string key/value pairs; defaults are supplied by code and need not be persisted. Validation rules beyond the specified choices/ranges are not business policy unless decided.

## Settings

| Key | Default | Purpose |
| --- | --- | --- |
| `business_name` | `Tiffinly Canteen` | Receipt header. |
| `business_day_cutoff` | `00:00` | Local time before which the previous date applies. |
| `receipt_mode` | `DETAILED` | `TOKEN_ONLY` or `DETAILED`. |
| `receipt_footer` | empty | Detailed receipt footer. |
| `default_payment_mode` | `CASH` | Initial POS payment selection. |
| `printer_type`, `printer_address` | unset | Gateway configuration, transport undecided. |
| `print_auto` | `true` | Automatic printing; false behavior needs decision. |
| `announce_auto` | `true` | Automatic announcement on ready. |
| `announce_digit_mode` | `DIGITS` | `DIGITS` or `NUMBER`. |
| `audio_volume` | `80` | Output volume; backend support/range must be verified. |
| `display_screen_index` | `1` | Chosen monitor index, subject to availability. |
| `display_max_tokens` | `12` | Maximum visible tokens in each board group. |
| `backup_dir` | `<data dir>/backups` | Configurable local/USB backup destination. |
| `backup_keep` | `30` | Number of newest automatic backups retained. |

Settings screen includes Test print, Test announcement, Test display, Backup now and Restore. When settings change, ensure dependent in-memory state is refreshed without changing historical order snapshots/business dates. Persisting settings must not depend on hardware being online.

## Startup

1. Take the single-instance lock on `<data dir>/tiffinly.lock`. A second copy shows a blocking message and exits before any bean opens the database. Then resolve the data directory and initialize DB/Flyway. On an existing DB, do not overwrite user data or rewrite committed migrations.
2. Run specified `PRAGMA integrity_check` off the FX thread. Require a single `ok` result. If corrupt, show a blocking error and offer restore; account for the fact a corrupt file may not support a normal safety backup. **Decided 2026-12-11:** the full check runs before Spring and Flyway, after the instance lock and any staged restore. A damaged file stops startup, so no backup of it is written. The window lists only files in `<data dir>/backups` that pass the full check; the chosen one is staged, and the app closes. The next start installs it and moves the damaged file and its sidecars to one `before-restore` name. The message is English only, because the language setting is inside the damaged database.
3. Re-queue persisted print jobs in `PENDING` or `PRINTING` and reconstruct ready-board state from committed `READY` orders. The worker must tolerate a previous physical print having succeeded before a crash.
4. Open main window and configured customer display when available. Run automatic startup backup; failure shows warning but doesn't block normal operation. Resolve timing if startup integrity fails: never create a misleading backup of a corrupt database.

SQLite `integrity_check`, `quick_check`, and `foreign_key_check` are distinct checks; only the full first check is specified at startup. Verify restored schema using Flyway history and application compatibility, not SQLite's internal schema counter.

## Backup

Use SQLite `VACUUM INTO` to produce a consistent snapshot while the app runs; don't copy only the live main `.db` while WAL may contain committed data. Run without an open transaction on the executing connection, on a background worker. Create unique destination names based on `tiffinly-YYYYMMDD-HHmmss.db`; SQLite requires destination not to exist or to be empty. Collision handling and preserving the exact naming convention need an explicit implementation choice. Bind the destination as an expression where supported by the JDBC driver, rather than interpolating an unescaped path. Test Windows paths and removable drive failure.

Automatic triggers: start, after cash-session close commits, and clean exit. Manual trigger: Settings. Keep the newest `backup_keep` automatic backups and delete older automatic ones only after a successful new backup. Distinguish automatic and manual files reliably; the specified filename alone does not. Do not delete arbitrary files in the chosen directory. Warn on failure without undoing a close or blocking normal operation.

`VACUUM INTO` is a consistent snapshot, but interruption during the operation can leave the destination incomplete or corrupt. Publish a successful backup only after the operation completes; validation and a collision-safe temporary/final name can help distinguish incomplete output. Check storage availability and test a restore, not just file existence.

**Decided 2026-12-10.** Names are `tiffinly-<kind>-YYYYMMDD-HHmmss.db` with kind `auto`, `manual`, `safety` or `before-restore`; a second file in the same second gets `-2`, `-3`. A failed snapshot is deleted, never listed. One automatic snapshot runs at each start on a background thread, and only `auto` files are pruned to `backup_keep`, newest kept, after the new file is written. Unrelated files in the folder are never deleted. No startup restore is performed; the restore is chosen in Settings.

## Restore

Specified intent: select backup, validate integrity and compatible schema, save a safety copy of current DB, replace it, restart. A robust implementation must quiesce application work, stop device workers and close every DB connection/pool before replacement; preserve the current database and any required WAL state as a coherent recovery artifact. Never overwrite the chosen backup. Validate the candidate before modifying current data; reject incompatible/newer schemas according to an explicit Flyway policy. On any failure, retain enough data to recover and give an actionable error.

Corruption and safety-copy fallback, exact atomic replacement behavior, OS-specific file locking and rollback if restart fails remain open. In particular, do not delete or pair stale `-wal`/`-shm` files with a different database blindly. Test interrupted restore and failure at each step on the target OS; the source does not specify enough to claim a complete restore algorithm.

**Decided 2026-12-10 for a running app:** Settings checks the chosen file, writes a `tiffinly-safety-*` snapshot of the current data, then copies the candidate to `restore-pending.db` and writes the `restore.pending` marker. The next start replaces the database before the pool opens, moving the old file and its sidecars to one `tiffinly-before-restore-*` name; a failure puts the old file back. The chosen backup is never modified. A corrupt live database at startup follows the rule in step 2: the full check runs before Spring, and the chosen backup is staged as above.

## Failure reference

| Failure | Required response |
| --- | --- |
| Printer offline | Order intact; job retries then `FAILED`, persistent indicator and reprint. |
| Audio error | Log and show non-blocking warning; order intact, repeat available. |
| Second monitor missing | Hide board, warn in settings, POS remains usable. |
| DB write failure | Roll back entire transaction including token; short actionable message. |
| `SQLITE_BUSY` | Busy timeout, one whole-operation automatic retry after known rollback, then error. |
| App crash during order | Uncommitted work is lost; committed data remains across a process crash. Re-enter unsaved cart. |
| Crash after commit before print | Re-queue pending/in-flight jobs on startup; possible physical duplicate. |
| Invalid status change | Reject and tell staff current state. |
| No open session | Force open-session dialog for POS. |
| Corrupt DB at startup | Blocking message, offer restore. |
| Backup fails | Warning; operation continues, committed close stays closed. |

Use SLF4J with rolling file logs in the data directory. Log hardware exceptions with stack traces. No secrets exist in MVP; don't log any that are introduced later. Measure save latency and hardware behavior on the actual device.

## Packaging

Create a self-contained native installer with `jlink` and `jpackage` for every approved OS/CPU target; Windows is assumed but must be confirmed. Bundle Java, JavaFX, app libraries, SQLite's matching native engine, migrations and offline resources so no separate application runtime or database install is needed. Verify printer/OS driver requirements for the actual model; universal driver-free support is not established. Pin and test current stable compatible dependencies; no app or installer has been built yet. Follow the [distribution release gate](technology-and-distribution.md#release-gate), including disconnected clean-machine installation, upgrade and user-data preservation tests.