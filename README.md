# Tiffinly

Offline, single-computer POS for a school canteen: a JavaFX desktop UI over
Spring Boot, with SQLite as the local system of record.

## Status

Skeleton, menu management and cash sessions are built, and the POS sells the
real catalog. The frontend is being finished next against a demo store, so
Orders, Kitchen, Reports and the customer board can be shown before their
backend exists; saving a real order, payments, hardware and backup are not
implemented yet. See `wiki/frontend-plan.md`.

## Build and run

Java 25 and the bundled Maven wrapper; no system Maven needed.

```bash
./mvnw -B -ntp test
./mvnw -B -ntp spring-boot:run
```

Development overrides: `-Dtiffinly.ui.view=menu`, `-Dtiffinly.ui.language=ne`,
and `TIFFINLY_DATA_DIR=<dir>` to point the database elsewhere.

## Design

`wiki/` is the implementation reference (source rules, decisions, open
questions). `wiki/design.md` is the visual and interaction language: graphite,
herb green and tandoor orange on warm mist, IBM Plex Sans and Mono, Lucide
icons, 8px spacing and 6–10px radii. `initial-tech-docs/` holds the source
specification the wiki cites.
