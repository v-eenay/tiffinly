# Frontend-first plan

Decided with the business owner on 2026-12-08. The frontend is finished, and shown to people, before backend work resumes. This changes sequencing only: no product rule is moved earlier, and every backend step in [testing and build](testing-and-build.md) keeps its exit gate. Product rules stay in [domain](domain.md); this page records UI scope, the demo state that stands in for unbuilt services, and what is explicitly not real yet.

## Where the frontend stands

| Screen | Built today | The demo pass adds |
| --- | --- | --- |
| Shell | Seven-entry rail, view swapping, `Ctrl+1`-`Ctrl+7`, English/Nepali switch, one stylesheet, 1024x700 | Warmer palette and larger type, shared button/card/empty-state styling, customer-board window management |
| POS | Real sellable catalog from the menu service, cart add/± and totals, payment chips, empty and load-failure states | Session gate, demo save with token feedback, keyboard shortcuts, cart kept across navigation, polish |
| Menu | Real category/item management: create, rename, reorder, availability, archive with cascade, show-archived | Polish only |
| Cash | Real open/close against the cash service, expected cash, warnings, closed summary | Polish and error-state review |
| Orders | Active demo orders with a status filter, token/order-number search, ready/complete/cancel actions; unpaid completion confirms and cancel asks for a reason. Reprint and Announce stay disabled | Polish only |
| Kitchen | Grid of large pending/preparing demo cards with big Start preparing and Ready actions | Polish only |
| Reports | Placeholder | Date presets plus a custom range, KPI tiles, payment-method table, CSV export of demo figures |
| Settings | Real branch settings persisted to the `settings` table: business name, cutoff, receipt mode and footer, default payment, auto-print/announce, display token count, backup folder and keep count; language mirror, customer-board control and demo-data reset. Test print/announce/display and backup/restore are disabled with a "not built" note | Polish only |
| Customer ready board | Its own stage: newest-ready tokens, display limit, 10-second highlight, full-screen on a second monitor and a resizable window when only one is attached; opened from Orders | Polish and display hardware wiring |

Beyond the demo: real order, token and payment persistence; printing, audio and display hardware; backup/restore; accounting-grade report queries; packaging.

## Decisions

| Concern | Decision |
| --- | --- |
| Scope and order | All seven screens plus the customer board, finished in the order below, with a polish pass on POS, Cash and Menu. |
| Demo state | One shared demo store for orders, tokens and the cart, saved to a local file so a show can resume after a restart, and reset on demand. It is clearly marked "Demo data", never writes to the business database, and is deleted when the real services land. |
| POS saving | Save follows the real rhythm: require an open cash session (the real Cash service), create a demo order, show the token large for two seconds, clear the cart, and disable Save while the save is in flight. |
| Orders | Active orders only (pending, preparing, ready) with a status filter, token/order-number search, and ready, complete and cancel actions. Completion of an unpaid demo order asks for confirmation; cancel requires a reason. |
| Kitchen | Cards in a grid, pending and preparing side by side in one scroll, with large Preparing and Ready buttons. The same demo orders as Orders. |
| Reports | Presets (today, last 7 days, this month) plus a custom from/to range, KPI tiles, a payment-method table and a CSV button. Figures are demo data. |
| Settings | Language, business name, business-day cutoff, receipt mode and footer, default payment mode, auto-print and auto-announce, display token count, backup folder and keep count — saved in the `settings` table. Test print, test announcement, test display and backup/restore stay visible but disabled with a "not built" note. |
| Language | English by default. The rail switch stays for quick demos and Settings mirrors the same choice; switching applies immediately everywhere. |
| Visual direction | Warmer canteen look: sunny yellow surfaces, tomato-red accent, charcoal ink, larger friendly type. Every colour and size still lives in the one stylesheet. |
| Customer ready board | Full-screen on a second monitor; a resizable window on the available screen when only one monitor is attached, so the board is demonstrable and never blocks POS. |
| Shortcuts | All shortcuts from [POS and screens](ui.md#default-shortcuts) are built in this pass. Digits follow the context rule recorded in [open decisions](open-decisions.md). |
| Window | 1024x700 default, resizable; the demo is also checked at 1366x768. |
| Sample marking | Each screen running on demo state carries a small "Demo data" chip. |

## Demo state

- One store, `ui/demo/DemoStore`, owned by the UI and used only by views. It holds demo orders (token, order number, business date, payment mode, lines with names and unit prices, status, timestamps) and the cart. It never touches `orders`, `payments` or any other business table, and no service reads it.
- Orders are created from the POS cart with the real open cash session's id, so the session gate is genuine. Token numbers increase per demo business date from 1.
- Status changes use only the transitions in [domain rules](domain.md#order-status-machine). A rejected attempt reports the current status, so the demo teaches the real rule instead of inventing one.
- The store persists to a small line-based file in the data directory (no new dependency) so a demo can resume; a Settings action clears it. Persistence is demo convenience, not durability.
- Reports and the board read the same store, so one save is visible everywhere in the walkthrough.
- When the real services land, the views swap the store for the service; `ui/demo` and its file are deleted. Nothing outside `ui` may reference the store.

## Phases

1. **Shell restyle.** New palette and type scale, shared card/button/hint/empty-state styling, consistent dialogs; verify 1024x700 and 1366x768.
2. **Demo store and POS.** Store, token sequence, status rules, file persistence and reset; POS session gate, demo save with token feedback, cart across navigation, all shortcuts.
3. **Orders, Kitchen and the customer board.** One store behind all three; filters, search and actions; board stage with display limit, highlight and single-monitor fallback.
4. **Settings.** Settings service and persistence, language mirror, display control, demo-data load and reset, disabled hardware and backup actions.
5. **Reports and polish.** Ranges, KPIs, payment table, CSV, Nepali parity, screenshots, final layout checks.

Exit criterion for the pass: every rail entry opens a working screen with no placeholder, and one walkthrough runs end to end — open session, sell with a token, see the order in Orders and Kitchen, mark ready, see the board, complete, close the session, read the reports, change settings and language.

## Not in this pass

- Real order, token, payment or refund persistence; POS Save writes demo state only.
- Printing, announcements, display hardware integration and reprint; `Ctrl+P` and `Ctrl+R` are visibly unavailable.
- Backup, restore and startup recovery.
- Accounting report queries and the report date-range policy, which remains open; the demo reports show demo figures only.
- Installer packaging and target-machine performance work.

## Testing

- `DemoStore` unit tests: token sequence per date, allowed and rejected transitions, cart arithmetic, persistence round-trip and reset.
- View tests for the new screens' states and the POS session gate; the existing bundle-parity test keeps English and Nepali key sets identical.
- No test may write demo state into the business database; the demo file lives under the injectable data directory.
