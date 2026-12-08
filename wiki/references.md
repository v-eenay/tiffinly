# Sources and technical references

## Project source

- [Tiffinly Technical Specification, Markdown](../initial-tech-docs/Tiffinly%20Technical%20Specification.md): version 1.0, 2026-12-08. Authoritative for product requirements and proposed schema.
- [PDF edition](../initial-tech-docs/Tiffinly%20Technical%20Specification.pdf) and [Word edition](../initial-tech-docs/Tiffinly%20Technical%20Specification.docx): same version and 17-section structure as Markdown. A full-document comparison found no distinct extracted alphanumeric tokens of at least four characters in the PDF, or at least three in Word, absent from Markdown. This heuristic does not establish semantic equivalence, ordering or formatting fidelity.

| Spec section | Wiki reference |
| --- | --- |
| 1-4 | [Architecture](architecture.md) |
| 5 | [Domain](domain.md) |
| 6 | [Database](database.md), plus exact DDL in source section 6.3 |
| 7 | [Service flows](service-flows.md) |
| 8 | [Hardware](hardware.md) |
| 9 | [UI](ui.md) |
| 10 | [Reports](reports.md) |
| 11-13 | [Operations](operations.md) |
| 14-15 | [Testing and build](testing-and-build.md) |
| 16 | [Architecture](architecture.md) and [index](README.md) |
| 17 | [Open decisions](open-decisions.md) |

For a grouped, requirement-level map with proposed verification targets, see [requirements traceability](requirements-traceability.md). The [system context](system-context.md), [use cases](use-cases.md) and [data relationships](data-relationships.md) provide analyst-oriented views of the same source.

Later user instructions supersede the source's Java LTS/JUnit 5 version constraints and strengthen self-contained installation and scalability. See [technology and distribution](technology-and-distribution.md) and [scalability](scalability.md) for the updated requirements and their upstream sources.

## Primary technical documentation

- [SQLite WAL](https://www.sqlite.org/wal.html): concurrency, checkpointing, WAL file handling, and WAL-reset bug/fixed releases.
- [SQLite PRAGMA reference](https://www.sqlite.org/pragma.html): foreign key configuration, `synchronous` durability, integrity checks, journal mode and busy timeout.
- [SQLite transactions](https://www.sqlite.org/lang_transaction.html): deferred transactions, read-to-write upgrades and `SQLITE_BUSY`.
- [SQLite UPSERT](https://www.sqlite.org/lang_upsert.html) and [RETURNING](https://www.sqlite.org/lang_returning.html): atomic token statement support and commit semantics.
- [SQLite VACUUM INTO](https://www.sqlite.org/lang_vacuum.html): live snapshots, destination restrictions and interruption risks.
- [Spring transaction-bound events](https://docs.spring.io/spring-framework/reference/data-access/transaction/event.html): `AFTER_COMMIT` and active-transaction behavior.
- [JavaFX application lifecycle](https://openjfx.io/javadoc/21/javafx.graphics/javafx/application/Application.html): `init`, `start`, `stop` and thread restrictions.
- [JavaFX Screen](https://openjfx.io/javadoc/21/javafx.graphics/javafx/stage/Screen.html): available-screen list and bounds.

These links explain platform behavior, not additional product requirements. Verify version-specific documentation for the dependency versions actually pinned and recheck relevant upstream fixes before release.