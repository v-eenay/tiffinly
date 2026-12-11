# Printer, audio and ready display

Source: specification section 8 and failure rules in section 13. Devices are optional at runtime and must never fail or roll back a committed order/payment. Domain modules do not import concrete hardware implementations. Device I/O runs off the FX thread and outside DB transactions.

## Printer

Target is an 80mm ESC/POS thermal printer; exact model and connection (USB, serial, network, OS raw queue) are undecided. The specified abstraction is:

```java
interface PrinterGateway {
    void print(ReceiptDocument doc) throws PrinterException;
    PrinterStatus status();
}
```

`ReceiptFormatter` transforms persisted order data into a device-independent `ReceiptDocument` (lines, alignment, size). An encoder converts the document to ESC/POS bytes; test formatting/encoding without physical hardware. Supply `NoopPrinterGateway` and `FilePrinterGateway` for development/tests. File output and printer connection setup must run in the background. ESC/POS commands, code page, printable width, cutting and connection behavior must be verified against the actual model, not assumed from the generic 80mm size.

Detailed receipt: canteen name header; large centered token; order number/date/time; item name, quantity, line total; total, payment method/status; configurable footer. `TOKEN_ONLY` is only the token block. Reprint creates a separate `REPRINT` job; do not modify or erase the original job. The reprint's exact snapshot and format are unresolved.

### Persistent print queue

1. A job is persisted with the order in its transaction. The after-commit listener wakes the single printer worker; it is not the durable queue itself.
2. The worker claims a job by a persisted state transition to `PRINTING`, sends it via gateway, and persists `DONE` on success or retry/final `FAILED` plus error on failure. Only one worker should process a job at a time.
3. Auto-retry up to three times with a short delay, then leave `FAILED`; exact attempt counting is unresolved. The UI shows persistent failure and exposes reprint. A gateway failure is never an order-save failure.
4. On restart, re-queue jobs left `PENDING` or `PRINTING`. Avoid concurrent duplicate claims and prevent startup recovery from overriding `print_auto=false` until the unresolved behavior is decided.

There is an unavoidable ambiguity if the printer physically prints and the app crashes before persisting `DONE`: replay may print a duplicate. Pending/in-flight jobs are recovered at least once, not exactly once physically. The specification provides explicit reprint as a new job after failure; it does not define a separate manual retry of the old `FAILED` job.

## Audio

```java
interface AnnouncementGateway {
    void speak(String text) throws AudioException;
}
```

Default text: `Token number %s is ready.` Digits are individually spoken by default; `NUMBER` is an alternative setting. The language defaults to English but needs sign-off. OS TTS (Windows SAPI via a process or Linux `espeak-ng`) versus offline prerecorded clips is undecided; clips are preferred in the spec for reliability. Implement behind the gateway. A single worker prevents overlapping announcements; queue capacity is 20 and overflow drops oldest. Repeat re-queues the last announcement for a token. Log failures, show a small non-blocking warning, and do not alter orders. The in-memory audio queue is not restored after a crash; unlike print jobs it has no durable job table. Apply volume from `audio_volume`; test actual selected backend support.

## Customer board

Use a second undecorated JavaFX `Stage` on the selected screen, full-screen. `Screen.getScreens()` returns the current observable list; a saved index is not a permanent physical monitor identity. If only one screen exists, hide the display and provide a menu action to open it windowed for testing. On a missing configured screen, warn in Settings, keep POS working, and avoid silently assuming the wrong screen.

Maintain `CustomerBoardState` in memory on the FX thread, driven by committed order status events. Rebuild from committed active rows at startup. Show three groups, top to bottom: `READY`, `PREPARING` and `PENDING`. The newest token is first inside each group. `display_max_tokens` (default 12) limits each group, so a full queue never pushes a ready token off the screen; hide overflow starting with the oldest and show a `+N more` line. The header count includes hidden tokens. Highlight a newly ready token for 10 seconds; a token that moves from preparing to ready moves between groups. Remove the token after a committed move to `COMPLETED` or `CANCELLED`. The first fill gets no highlight. Show the token and the state only, never names, prices or notes. Use high-contrast large text, local assets only, and no separate process or internet.

Race-test startup rebuild versus status events so a late snapshot cannot overwrite a newer transition. `ready_at` behavior on repeat readiness, handling tied timestamps, and restart highlight are not specified; see [open decisions](open-decisions.md).