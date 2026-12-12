# Customer board, live menu and kitchen states plan

> **Status 2026-12-11 — the board and kitchen slices are built, including the kitchen
> live refresh; the live menu event is not.** The three decisions in section 2 are approved and recorded in the
> [open decisions](open-decisions.md) log. Sections 1, 3 and 4 describe the state before
> the build. The board now has three groups with one limit per group, and the kitchen
> now has a filter row with counts and the moves each state allows, including the
> unpaid-complete confirmation. Both have the new words in English and Nepali. The
> source [domain rules](domain.md) and the decision log stay the authority.

## Goal

1. The customer board shows the state of every active order, not only ready orders.
2. A menu change in Menu shows on the POS without a trip to another screen.
3. Kitchen shows every active order state and offers the moves that state allows.

## 1. What the code does today

### Customer board

- `ui/board/ReadyBoardState.java` keeps only orders in `READY`. A committed status
  event removes the token and adds it again only when the new state is `READY`.
- `ui/board/BoardWindow.java` draws one tile per ready token. The tile is the token
  number only. The title is `board.title` ("Ready orders"). Empty text is
  `board.empty` ("Nothing is ready yet.").
- The board reads the limit from `display_max_tokens` on each repaint, puts the newest
  ready token first, and tints a new token for ten seconds.
- `wiki/hardware.md` and `wiki/domain.md` say the board shows `READY` orders only.

### POS and menu

- `PosView` reads the catalog in its constructor and again in `onShown()`. The shell
  keeps each screen, and calls `onShown()` only when the operator selects that screen
  again.
- `MenuServiceImpl` writes the change and sends no signal. `MenuView` then reloads its
  own two tables only.
- Result: the POS tiles stay old while the POS is on screen. They change only after
  the operator leaves the POS and comes back. The board never changes at all.
- A return to the POS should already re-read the menu, and `PosViewTest` covers it. If
  the owner sees old tiles even after a return, reproduce that first and treat it as a
  bug, not as a missing feature.

### Kitchen

- `KitchenView.refresh()` asks for `activeOrders()` and keeps only `PENDING` and
  `PREPARING`. `READY` orders are invisible here.
- Each card has "Start preparing" (pending only) and "Ready". There is no way back, no
  cancel and no complete.
- The list is read in the constructor, on `onShown()` and after a card action. A move
  made in Orders does not show until the operator leaves and returns.

## 2. Decisions needed before the build

| # | Question | Recommendation | Why |
| --- | --- | --- | --- |
| D1 | May the customer board show `PENDING` and `PREPARING` tokens? | **Yes.** Show token and state only. Do not show item names, prices, notes or order numbers. | The owner asked for it. It is a change to [hardware](hardware.md) and [domain](domain.md), so record it in [open decisions](open-decisions.md) when approved. |
| D2 | Do we add new order states such as `PACKED` or `HANDED_OVER`? | **No new state now.** Use the five states in the state machine. | A new state changes the schema `CHECK`, the state machine, history, reports and every screen. The current five already answer "waiting, preparing, ready". A new state can be added later with a migration. |
| D3 | What does `display_max_tokens` limit after the change? | **One limit per group.** Each board group shows at most that many tokens. | A full queue of waiting orders must never push a ready token off the screen. |
| D4 | Which actions does a kitchen card offer? | **The moves the state machine allows**, as in Orders: start, ready, back, complete, cancel with a reason. | One rule set, two screens. No new policy. |
| D5 | Does the board show a per-state count? | **Yes**, a count in each group header. | A customer reads "Ready to collect 3" faster than a wall of numbers. |

If the owner wants a real new state such as "packed", that is a separate slice: a
`V003` migration, a new enum value, new history and report rows, and a wiki decision.
Do not fold it into this work.

## 3. Target design: the customer board

### Layout

```text
+---------------------------------------------------------------+
|  Canteen name                                    12:41       |
|                                                               |
|  READY TO COLLECT  3                                          |
|  [ 014 ] [ 013 ] [ 011 ]                                      |
|                                                               |
|  BEING PREPARED    4                    IN THE QUEUE    5     |
|  [ 018 ] [ 017 ] [ 016 ] [ 015 ]        [ 023 ] [ 022 ] ...   |
|                                                               |
|  Collect your order at the counter.                           |
+---------------------------------------------------------------+
```

- One stage, as today. Full-screen on the chosen second monitor. A resizable window
  when only one monitor exists.
- Three groups, top to bottom: ready (largest), preparing (middle), waiting
  (smallest). Ready gets its own full-width band, so it reads first from a distance.
- Inside a group the newest token is first. The group header shows the name and the
  count of all active tokens in that state, not only the shown ones.
- Overflow shows one quiet line: `+4 more` (`board.more`). The limit hides the oldest.
- If every group is empty, one message replaces the three groups: "No orders are
  active right now." (`board.empty`). Existing text "Nothing is ready yet." no longer
  fits the screen.

### Size and contrast

| Element | Window (compact) | 1080p TV | 4K TV (large) |
| --- | --- | --- | --- |
| Ready token | 72 px | 120 px | 168 px |
| Preparing token | 44 px | 72 px | 96 px |
| Waiting token | 36 px | 56 px | 72 px |
| Group label | 14 px | 22 px | 28 px |
| Count | 14 px | 22 px | 28 px |

- Token tiles keep the same shape at every size: square, dark ink on a light tint,
  one hairline border, IBM Plex Mono, three digits.
- Ready uses the ready tint, preparing the preparing tint, waiting the pending tint.
  The state is also a word in the group header, so colour is never the only signal.
- A new ready token keeps the ten-second tint and the existing `Motion.highlight`.
- A token that moves from preparing to ready **moves** between groups. It does not
  disappear and reappear elsewhere.

### Wording

| Key | English | Notes |
| --- | --- | --- |
| `board.title` | Order status | Was "Ready orders". |
| `board.readyGroup` | Ready to collect | Group header. |
| `board.preparingGroup` | Being prepared | Group header. |
| `board.waitingGroup` | In the queue | Group header. |
| `board.count` | `%d` single value in the header | Number only, no word, so it fits any language. |
| `board.more` | `+%d more` | Overflow line. |
| `board.empty` | No orders are active right now. | Replaces the old ready-only sentence. |
| `board.collect` | Collect your order at the counter. | Keeps today's sentence. |

Nepali uses the nouns already in `status.*`: पर्खाइमा, तयार हुँदै, तयार. The
translation must be checked by a Nepali speaker before release.

### Behaviour

- Startup: read all active orders once and fill the three groups.
- A committed `OrderStatusChanged` event moves the token to its new group, or removes
  it for `COMPLETED` and `CANCELLED`.
- The revision guard in `ReadyBoardState` (`seed` rejects a stale snapshot) stays. It
  already prevents a late read from undoing a newer event.
- The one-second tick still only changes the clock and expires the tint. It does not
  rebuild the tiles.
- No item names, no prices, no order numbers, no notes on the customer screen.

## 4. Target design: Kitchen

### Filter row

Replace the plain grid with a filter row and a grid:

```text
Kitchen
All 12   Waiting 5   Preparing 4   Ready 3        [Retry]
+-----------------------------------------------------------+
| 023  WAITING      | 018  PREPARING   | 014  READY          |
| 2x Veg Momo       | 1x Chowmein      | 3x Milk Tea         |
| ORD-...-00023     | ...              | ...                 |
| [Start preparing] | [Ready]          | [Complete]          |
| [Ready] [Cancel]  | [Back to waiting]| [Back to preparing] |
|                   |                  | [Cancel]            |
+-----------------------------------------------------------+
```

- Default filter is **All**, so the kitchen sees the whole board on arrival.
- Each filter button shows its count. Counts come from the same read as the cards.
- Cards sort by state (waiting, preparing, ready), then by token number, oldest first.
  Old work goes first. The current screen sorts waiting before preparing; keep that.
- The header line `kitchen.context` becomes "12 active" instead of "12 waiting", because
  ready orders now count too.

### Actions per state

| Card state | Primary | Secondary | Danger |
| --- | --- | --- | --- |
| `PENDING` | Start preparing | Ready (skip preparing) | Cancel |
| `PREPARING` | Ready | Back to waiting | Cancel |
| `READY` | Complete | Back to preparing | Cancel |

- Every button calls `OrderService.changeStatus(id, expected, next, reason, confirmed)`
  with the state the card shows, exactly as today. A stale card is rejected and the
  list is read again.
- **Complete** on an `UNPAID` order asks for confirmation, as Orders does. The answer
  goes into `unpaidCompletionConfirmed`, so the audit row is written.
- **Cancel** asks for a reason. An empty reason cannot be saved. The dialog reuses the
  Orders cancel dialog and `orders.cancelReason` text.
- Disable all card buttons while a change is in flight (existing `busy` property).
- A ready card stays visible until the order is completed or cancelled. This is the
  main change: the kitchen can now see and finish the last step.

### Live refresh

- Add a committed status listener, like the board uses, so a move from Orders shows in
  Kitchen without a screen change.
- Keep the existing read after each action. The listener covers the other screen.
- **Built 2026-12-11:** `ui/OrderStatusUpdates` forwards each committed change to the
  kitchen. Reads are coalesced, and a kitchen that is not on screen skips the read and
  reads again in `onShown()`. `KitchenViewTest` covers the cross-screen change.

### Empty and error states

- Empty filter: "No orders in this state." (`kitchen.emptyFilter`), with the other
  filters still usable.
- No active orders: keep the current "Kitchen is clear" message.
- Load failure: keep the current message and Retry button.

## 5. Target design: live menu on the POS

### Cause

`MenuServiceImpl` writes and returns. Nothing tells the POS. The POS reads the menu
again only when the shell shows it again.

### Change

1. Add a small record `MenuChanged` in the `menu` package. Send it with
   `ApplicationEventPublisher` after each successful write that can change what the
   POS shows: category create, rename, availability, archive, unarchive, order;
   item create, update, availability, archive, unarchive, order.
2. `MenuServiceImpl` publishes inside the write method. A
   `@TransactionalEventListener(phase = AFTER_COMMIT)` in the view layer receives it,
   so a rolled-back write never refreshes the POS.
3. `PosView` subscribes once. On the event it runs the existing
   `loadCatalogue(false)` on its worker, with a 150 ms debounce, so a move of five
   items does not send five reads.
4. `MenuView` keeps its own reload. The event is an addition, not a replacement.

### Cart rules while the catalog changes

Keep today's rules, and say them in one place:

- An item that is archived or deleted from the menu leaves the cart, and the cashier
  sees `pos.cart.changed`. (`dropGoneCartLines` already does this.)
- An item that becomes unavailable stays in the cart but its tile is disabled. Saving
  is still allowed for a line already in the cart, because the price and name are
  snapshots taken at save time. If the owner wants the opposite, that is a new rule.
- A price change shows on the tile. A line already in the cart keeps the price the
  cashier saw. The service snapshots the current price at save, so the receipt and the
  total always agree with each other.

### Also

- The Orders screen and the kitchen already re-read on show. They do not need this
  event in this slice.
- First check the return path by hand. If a menu edit still does not show after a
  return to the POS, find that defect before adding the event; the event would hide it.
- The event carries no payload. The views read the services, so no stale copy of the
  menu travels through the event.

## 6. Build steps

Each step ends with a compiling tree and a passing focused test. Do not start the next
step on a red build.

### Step 0 — Record the decisions

- Add the approved rows to [open decisions](open-decisions.md): board states, limit
  meaning, kitchen actions.
- Update [hardware](hardware.md#ready-board) and [domain](domain.md#order-status-machine)
  to say the board shows three active states.
- Update [ui](ui.md) screen table and [frontend completion plan](frontend-completion-plan.md).
- No code.

### Step 1 — Board state holds three states

Files: `ui/board/ReadyBoardState.java` (rename to `CustomerBoardState`), `Shell.java`,
`BoardWindow.java`, `src/test/.../ReadyBoardStateTest.java`.

- `Token` gains `OrderStatus status`.
- `seed(revision, activeOrders)` adds `PENDING`, `PREPARING` and `READY` orders.
- `onStatusChanged` moves the token instead of add/remove by ready only. It removes on
  `COMPLETED` and `CANCELLED`.
- `visible(limit)` becomes `visible(OrderStatus state, int limit)`, newest first.
- A `counts()` method returns the number of active tokens per state, for the headers.
- Keep the revision guard and the listener list.
- Tests: seed with three states; move preparing to ready; complete removes; cancel
  removes; a stale seed is rejected; the limit applies per state; counts are right.

### Step 2 — Board window and style

Files: `ui/board/BoardWindow.java`, `src/main/resources/ui/app.css`,
`src/main/resources/ui/i18n/messages.properties`, `messages_ne.properties`,
`src/test/.../ui/style/VisualBaselineTest.java`.

- Build three groups with a header (name, count) and a token row.
- Ready group full width; preparing and waiting side by side in one row, each half
  width, wrapping to a column on a narrow window.
- Add `board-group`, `board-group-title`, `board-count`, `board-more`,
  `board-tokens-ready|preparing|waiting` classes.
- Set the sizes from section 3 in `board`, `board-compact` and `board-large`.
- The empty message replaces all groups when every count is zero.
- Check the board at 1024x700, 1366x768 and a 1920x1080 full screen. View a real
  screenshot of each; a build is not a visual check.

### Step 3 — Kitchen states and actions

Files: `ui/screen/KitchenView.java`, `ui/i18n` bundles, `ui/app.css`,
new `src/test/.../ui/screen/KitchenViewTest.java`, `Shell.java` if the constructor
gains a listener.

- Read all active orders, not only pending and preparing.
- Add the filter row and counts. Keep the filter in the view, not in a service.
- Add the action buttons from section 4. Reuse the Orders confirmation and reason
  dialogs; extract that dialog into a shared helper if the copy would be large.
- Add `kitchen.filter.all|waiting|preparing|ready`, `kitchen.complete`,
  `kitchen.backToWaiting`, `kitchen.backToPreparing`, `kitchen.cancel`,
  `kitchen.emptyFilter`, `kitchen.context` (%d active).
- Listen for committed status events and refresh.
- Tests: counts per filter; a ready card shows Complete; an unpaid complete asks for
  confirmation; cancel with an empty reason does nothing; a stale card reports the
  current state and does not write history; a status event refreshes the grid.

### Step 4 — Live menu on the POS

Files: new `menu/MenuChanged.java`, `menu/MenuServiceImpl.java`,
`ui/screen/PosView.java`, `src/test/.../PosViewTest.java`,
`src/test/.../menu/MenuServiceTest.java`.

- Publish after commit. Test that a failed write publishes nothing.
- POS subscribes, debounces, reloads, and keeps the shown category and the cart.
- Tests: a menu event adds a new item and a new category without navigation; a failed
  write sends no event; a price change updates the tile and keeps the cart line.

### Step 5 — Finish

- Add the two new screens to [open decisions](open-decisions.md) and the [testing and
  build](testing-and-build.md) gate list.
- Run `./mvnw -B -ntp test`, then one `./mvnw -B -ntp compile`.
- View the board and kitchen on screen with demo data. Report what was seen, not what
  the code should do.
- Commit in small slices. Push only when asked.

## 7. Acceptance checks

| Check | Pass condition |
| --- | --- |
| Board, waiting order | Token appears in "In the queue". |
| Board, start preparing | Same token moves to "Being prepared". No gap, no duplicate. |
| Board, ready | Same token moves to "Ready to collect" and is tinted for 10 s. |
| Board, complete or cancel | Token leaves the board. |
| Board, limit 3 with 5 ready | Three newest ready tokens show, plus `+2 more`. |
| Board, restart | Groups rebuild from the database. No tint on the first fill. |
| Menu, new item | POS shows the item at once, without leaving the POS. |
| Menu, price change | POS shows the new price; the cart total does not change under the cashier. |
| Menu, archived item | The item leaves the POS and the cart, with a short message. |
| Kitchen, all filter | Waiting, preparing and ready cards all show, with counts. |
| Kitchen, unpaid complete | Confirmation appears; Cancel writes nothing; Confirm completes and audits. |
| Kitchen, stale card | The move is refused with a short reason and the card shows the real state. |
| Kitchen, move in Orders | The kitchen card changes without a screen change. |
| Language | Every new key exists in English and Nepali. |

## 8. Risks and limits

- **Board privacy.** Tokens alone are safe. Never add customer names or item names.
- **Board readability.** A busy lunch can fill three groups. The per-group limit and
  the `+N more` line keep it readable; test with 30 active orders.
- **Token ambiguity across days.** The existing open decision stands: a previous day's
  token can repeat today's. This plan does not fix it.
- **Two screens, one state.** Kitchen actions and Orders actions both write through
  the guarded transition. No new race is added.
- **A new state is not free.** If the owner insists on a sixth state, stop here and
  write a separate plan with a migration, history, reports and tests.
- **No hardware change.** The board stays a JavaFX stage on a local screen. No network,
  no separate process.

## 9. Out of scope

- Customer-facing item detail, order tracking by phone or web, and QR codes.
- Sound on the board. Announcement stays in Orders and on READY only.
- New order states, discounts, taxes, partial payment.
- A second app window for the kitchen.
