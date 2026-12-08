# POS and screens

Source: specification section 9, with related rules in sections 5, 8, 10 and 11. One main JavaFX window with navigation rail; a separate stage is used only for the customer ready board. Design for one fast operator and keep POS one navigation action away. Do not put domain validation in controllers.

## Screens

| Screen | Required capabilities |
| --- | --- |
| POS, default | Category tabs, item grid, editable cart, payment mode, one-action save and prominent token feedback. |
| Orders | Active list, status filter, token/order-number search, valid status actions, cancellation, payment, refund and reprint. |
| Kitchen | Large pending/preparing order cards showing items and quantities, with preparing/ready actions. |
| Cash | Open/close session and session summary. |
| Reports | Read-only reports and CSV export, see [reports](reports.md). |
| Menu | Categories/items management, ordering, availability and archive. |
| Settings | All settings, test print/announcement/display, backup and restore, see [operations](operations.md). |

Orders and Kitchen may be shown side by side later; that is not required for MVP. POS layout: categories and large touch/mouse-friendly item buttons at left; current order lines, quantities, line totals and total always visible at right. Unavailable items remain visible but disabled. Select/click to add; `+`/`-` adjust quantity; digits set quantity for selected line. Resolve the numeric-key ambiguity in [open decisions](open-decisions.md).

## Save workflow

- Payment choices: Unpaid, Cash, Fonepay, eSewa, Khalti; default setting is Cash. Digital verification is manual; do not imply the app verifies transfers.
- One save action uses the selected mode and visible summary; no separate confirmation screen. Prevent repeated submissions while a save is in flight.
- If no session is open, force the open-session dialog. On successful commit, show the token large for two seconds, clear cart and be ready for the next order. The print runs independently. On a known failed save keep the cart and show an actionable error.
- A paid cancellation prompts for a separate refund; cancelling a prompt must not mutate payment records. Completing an unpaid order requires explicit confirmation, with audit. Warn on closing a session with active orders but allow close.

## Default shortcuts

| Key | Action |
| --- | --- |
| `Ctrl+Enter` | Save with selected payment mode. |
| `F1`-`F5` | Select Unpaid, Cash, Fonepay, eSewa, Khalti, respectively. |
| `Esc` | Clear cart, confirming if nonempty. |
| `Ctrl+1`-`Ctrl+7` | Navigate the seven screens. |
| `Ctrl+F` | Focus order search. |
| `Ctrl+P` | Reprint selected order. |
| `Ctrl+R` | Repeat announcement for selected ready order. |
| `1`-`9` on POS | Quick-add first nine items in active category, subject to unresolved focus precedence. |

## UI state and feedback

Run services off the FX thread; marshal results back to it. Keep navigation, cart and button states consistent while async actions run, and show current status when a stale transition is rejected. Orders and payment are separate statuses and should not be visually conflated. Show persistent print failure indicator and per-order reprint; audio errors are small, non-blocking warnings. A missing monitor must not disable POS. Show corruption as a blocking recovery error, and backup failures as non-blocking warnings. User-facing errors should be short and suggest the next action. Keyboard behavior and hardware feedback must work offline.

## Frontend structure

Decided with the business owner on 2026-12-08. These are UI and engineering choices, not new business rules; the screens table above remains authoritative for what each screen can do.

| Concern | Decision |
| --- | --- |
| Screens in the first pass | All seven: POS, Orders, Kitchen, Cash, Reports, Menu, Settings. Each is a real view from the start. A view whose feature has not landed shows its layout and clearly labelled sample content instead of being absent, so `Ctrl+1`-`Ctrl+7` and the operator's muscle memory never change later. |
| Shell | One `Stage`, one `Scene`, one content area. A left navigation rail with icon and label, seven entries, one clear active state; selecting an entry swaps the view in place. |
| Kitchen | Its own screen, not a tab inside Orders, and not the side-by-side Orders/Kitchen layout the source allows later. |
| Customer ready board | Not in the first pass. The separate stage arrives with the display step of [hardware](hardware.md). |
| Window | 1024x700 default, resizable. Layouts grow and shrink, so 1366x768 and larger need no second design. |
| Blocking decisions | Modal dialogs: open session, unpaid completion confirmation, cancel reason, refund reason and payment reference. Non-blocking notices (print failure, audio warning, backup warning) stay inline on the screen. |
| Styling | One app-wide stylesheet with a small token set for colour, spacing and type scale. No per-view colours or sizes. |
| Content before services exist | Views render static sample data from in-memory UI models, labelled as sample. That data is never the authority for prices, availability or order validity, and each view is replaced by its real service feature by feature. |
| Language | English and Nepali, switchable in Settings. Every user-visible string comes from a resource bundle; view code holds no string literals. The default language and live-versus-restart switching are open; see [open decisions](open-decisions.md). |
| Money in the UI | Integer paisa in models and view models; formatted as NPR only at the view boundary. |
| Order of work | Shell and navigation first, then POS, then the remaining views. |
| Menu screen | Categories on the left, the selected category's items on the right. Availability and archive are separate actions; archiving a category asks for confirmation and archives its unarchived items with it; archived rows are hidden behind a "Show archived" toggle and can be unarchived. Built in the menu slice. |
| POS screen | Tabs and item buttons come from the menu service, not sample data: only available, unarchived categories get a tab (an unavailable or archived category's tab is hidden), an unavailable item stays visible but disabled, and the cart starts empty. Built in the POS slice; saving orders belongs to step 6. |
| Cash screen | Shows the open session with its business date, opening time and opening float, or the opening form when none is open. Closing asks for the counted cash and an optional note, shows the expected cash, and warns about unfinished orders and a session that outlived the business-day cutoff; afterwards the closed session's expected, counted and difference stay on screen until the next session opens. Built in the cash-session slice. |

Views are code-built, per [architecture](architecture.md). A view calls application services and renders their results; it holds no business rules, no SQL and no formatting rules beyond display.
