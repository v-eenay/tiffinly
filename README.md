# Tiffinly

Offline, single-computer POS for a school canteen: a JavaFX desktop UI over
Spring Boot, with SQLite as the local system of record.

## Status

Skeleton, menu management and a POS that sells the real catalog are built.
Orders, payments, cash sessions, reports, hardware and backup are not yet
implemented, and saving an order is still disabled.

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
questions). `initial-tech-docs/` holds the source specification the wiki cites.
