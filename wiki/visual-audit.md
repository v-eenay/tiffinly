# Tiffinly visual QA and premium-design audit

First reviewed on 2026-12-09 against `wiki/design.md` (the authority for look and
feel). Re-issued on 2026-12-10 after packages A–H and steps P1–P10 were built.
This page is a review record, not policy. The sequenced plan that closes the
findings is in [the premium plan](premium-plan.md).

## Verdict (re-issued 2026-12-10)

Score: **8.5 / 10**. The 2026-12-09 score was 5.5.

All 65 findings are closed except V-58. It is closed in code, but no real
screen-reader run has proven it. Every other finding has an automated gate or a
reviewed baseline behind it. N-01 closed on 2026-12-11. Five items stay open as
N-02 to N-06 below. The score stays below 10 until the open items close and a
fresh reviewer signs it,
because the plan asks for a five-user test and a screen-reader pass, not only
tests.

| Area | 12-09 | Now | Proof |
| --- | --- | --- | --- |
| Brand and identity | 6 | 9 | Rail mark, grouped navigation, branch and version footer |
| Layout and composition | 4 | 9 | Baselines at four sizes; Kitchen cards fill the row at 1600px and up (N-01 closed) |
| Typography | 6 | 9 | One bundled family for Latin and Devanagari; `रू` is not mono (N-02) |
| Colour and contrast | 5 | 10 | `ContrastTest` on the token pairs |
| Component consistency | 4 | 10 | `StyleContractTest` and `DialogsTest`: no default skin on any screen |
| States | 3 | 9 | Skeleton and Retry on every async read; success and undo on Orders and Kitchen |
| Motion | 2 | 9 | `Motion` durations, reduced-motion switch, pressed states |
| Copy and language | 6 | 8 | Copy table and lakh grouping; native-speaker review open (N-05) |
| Accessibility | 4 | 8 | `AccessibilityTest`: names, 40px targets, no sort; screen reader open (N-03) |
| Data display | 6 | 9 | Content-height tables, no blank stripes, top-items panel |

## Evidence for this re-issue

All commands ran on Windows at 100% scaling on 2026-12-10.

- `./mvnw -B -ntp test` — **174 tests, 0 failures** (173 before this package).
- `ContrastTest` 2 tests — every text pair in `app.css` meets 4.5:1.
- `StyleContractTest` 2 tests — no screen uses an unclassed button or field.
- `AccessibilityTest` 6 tests — field names, chip names, 40px targets, disabled
  sorting, the inline hardware reason, and now the payment and refund dialogs:
  every dialog field has a name, every dialog button has a base class and a 40px
  height, and every payment method has text.
- `VisualBaselineTest` — 56 baselines, 7 screens × 4 sizes × 2 languages. All 56
  were compared. Eight Reports images were regenerated and reviewed: the payment
  table lost its empty **Refunds** column header because the key
  `reports.refunds` was missing from both bundles. The key is now present in
  English and Nepali, and the review of `reports-en-1366x768.png` and
  `reports-ne-900x600.png` shows the header and no clipping.
- Reviewed in P9: `pos-en-1024x700.png` (session line under the title) and
  `settings-en-1366x768.png` (clean form, no unsaved marker).
- Settings baselines (2026-12-11): the screen picker read the displays from the
  machine itself, so the four 1366 and 1920 images changed when a second monitor
  was plugged in. `SettingsView` now takes the displays from a source that
  `Shell` passes in, and `VisualBaselineTest` passes one screen. The four stored
  images needed no change.

## Findings status

Every 2026-12-09 finding is marked below. The full text of each finding stays in
this page as the record of that review.

| ID | Finding, in one line | Status | Evidence |
| --- | --- | --- | --- |
| V-01 | POS grid used less than half the screen | Closed | Responsive tile grid; POS baselines |
| V-02 | Cash was one small card in a void | Closed | Two-column session and overview layout |
| V-03 | Settings was one column with a stray save bar | Closed | Two-column grid, aligned save bar, unsaved marker |
| V-04 | Reports left a blank lower half | Closed | Content-height tables plus top-items panel |
| V-05 | Kitchen showed two cards per row | Closed | Responsive tiles; N-01 for 1920 |
| V-06 | Board did not scale to its screen | Closed | Board scales for TV and window; clock and branch |
| V-07 | Tables stretched with blank striped rows | Closed | Content-height tables; baselines |
| V-08 | Menu panes ended at different heights | Closed | Equal row constraints |
| V-09 | Field widths ignored content | Closed | Content-sized fields and styled pickers |
| V-10 | Nepali did not use the bundled font | Closed | Bundled Devanagari face, also in dialogs |
| V-11 | Nepali copy broke awkwardly | Closed | Shorter strings; orphan danda gone |
| V-12 | Mixed-script demo catalog | Closed | Demo layer deleted in P9; catalog is real canteen data |
| V-13 | Money grouping was not Nepali | Closed | `MoneyTest.groupsNepaliRupeesInLakhs` |
| V-14 | Item names truncated | Closed | Two-line wrap in POS, Kitchen and Menu |
| V-15 | Prices jumped between cards | Closed | Price pinned to the card bottom |
| V-16 | Order numbers used two styles | Closed | One secondary mono style |
| V-17 | White on herb green failed contrast | Closed | `ContrastTest` |
| V-18 | Demo chip failed contrast | Closed | Chip removed; contrast tokens tested |
| V-19 | Muted text was marginal | Closed | Darker muted ink in `ContrastTest` |
| V-20 | Disabled controls were unreadable | Closed | Disabled surface and ink pair, tested |
| V-21 | Status colours bypassed tokens | Closed | Status and danger tokens at `.root` |
| V-22 | Borders were almost invisible | Closed | Stronger border token, tested |
| V-23 | Dialogs ignored the design language | Closed | One `Dialogs` factory; `DialogsTest` |
| V-24 | Menu and Cash used default controls | Closed | `StyleContractTest` fails on an unclassed control |
| V-25 | Two primary buttons in one bar | Closed | One primary action per order state |
| V-26 | Two selected styles for language | Closed | One selected treatment |
| V-27 | Three shapes for filters and actions | Closed | Shared segmented and action styles |
| V-28 | Read-only checkboxes looked editable | Closed | Status shown as a chip |
| V-29 | Grid, focus and selection were unclear | Closed | Distinct hover, pressed, selected, focus |
| V-30 | Hover made every button green | Closed | Hover is a border and surface step |
| V-31 | Icon presence was inconsistent | Closed | One icon rule for header and destructive actions |
| V-32 | Button grammar was inconsistent | Closed | Verb + object; one label per action |
| V-33 | Two meanings for "Cancel" | Closed | "Cancel order" and "Keep order" |
| V-34 | Dialog owners were inconsistent | Closed | `Dialogs.form` sets the owner; new `build`/`ask` split |
| V-35 | Tooltips were the only reason for disabled actions | Closed | Inline hardware note, gated by `AccessibilityTest` |
| V-36 | Empty kitchen was one grey sentence | Closed | `EmptyState` with a heading and a next action |
| V-37 | Empty POS cart was one line | Closed | Centred empty cart with a hint |
| V-38 | Empty reports contradicted themselves | Closed | Table hidden when empty; one empty block |
| V-39 | Empty and no-match orders looked the same | Closed | Separate text and action for each case |
| V-40 | No loading state anywhere | Closed | Skeleton on POS, Orders, Kitchen, Cash, Menu, Reports |
| V-41 | "Saving" was only a disabled button | Closed | "Saving…" label near the action |
| V-42 | Success was silent | Closed | Local confirmation with Undo |
| V-43 | Cancel reason was discarded | Closed | Reason is saved with the status change |
| V-44 | No inline validation in Settings | Closed | Field error plus a summary near Save |
| V-45 | No transitions | Closed | 120 and 180ms motion, reduced-motion switch |
| V-46 | No pressed feedback | Closed | 1px sink and ink border on press |
| V-47 | Hover did not aid discovery | Closed | Key badges and a shortcut legend |
| V-48 | Token overlay vanished | Closed | Last token stays in the cart header |
| V-49 | "All active" was awkward | Closed | "All orders" |
| V-50 | Same action had four names | Closed | Copy table; one canonical label |
| V-51 | Demo chip competed with danger | Closed | Demo marking removed |
| V-52 | Errors had no recovery action | Closed | Retry on every load failure |
| V-53 | POS header had no context | Closed | Business date, session state, operator (P9) |
| V-54 | Nepali save hint ended with an orphan danda | Closed | Shorter string; checked at 900px |
| V-55 | Contrast failures blocked AA | Closed | `ContrastTest` |
| V-56 | Steppers were 28×28px | Closed | 40px targets, measured by `AccessibilityTest` |
| V-57 | Focus was invisible | Closed | Two-tone focus ring on every control |
| V-58 | No accessible names or label links | Part closed | Names gated by test; real screen-reader run open (N-03) |
| V-59 | Shortcut discovery was limited | Closed | Settings list; `Ctrl+P` and `Ctrl+R` added in P9 |
| V-60 | Tables sorted without sense | Closed | Sorting disabled, gated by test |
| V-61 | Wordmark had no mark | Closed | Mark, wordmark, branch and version footer |
| V-62 | No hierarchy under the screen title | Closed | Count and context lines per screen |
| V-63 | Rail had no grouping | Closed | Sell and Manage groups; Settings pinned |
| V-64 | Board had no customer context | Closed | Branch, clock, collect line, fade |
| V-65 | No window-level polish | Closed | Per-screen title and app icon |

## Open items (new findings, 2026-12-10)

N-01 closed on 2026-12-11; its record is below the table.

| ID | Level | Finding | Next step |
| --- | --- | --- | --- |
| N-02 | S3 | The Nepali rupee sign `रू` does not use the mono face. JavaFX cannot take a font-family fallback list. | Draw the sign with a small mono label, or accept it and note it. |
| N-03 | S2 | No real screen-reader run. Narrator was not started against the app. | Run Narrator on POS, Orders and Settings with a keyboard-only path. |
| N-04 | S2 | The five-user first-glance test was not run. Gate 8 is unproven. | Run the test with five people who have not seen the app. |
| N-05 | S2 | No native Nepali speaker has signed off the copy. | One review pass over both bundles. |
| N-06 | S2 | The 80mm printer, the OS speaker and a second monitor are tested with mocks only. | Run one real print, one real announcement and one board on a second screen. |

### N-01 · Closed 2026-12-11

At 1920×1080 two waiting cards sat at 250px each and left the rest of the board
empty, because the column count came from the width alone. The grid now sets its
columns from the card count, so a short list shares the row: 827px per card at
1920 and 566px at 1366. The rows stay even, so seven cards take 4 + 3, not 6 + 1.
On a board 1600px wide or more the card also takes more depth, about a third of
its width, and its actions sit on the bottom edge, next to the thumb. A card
never gets shorter than its own content, so a nine-line order is not clipped.
`KitchenViewTest` gates all three: a wide row, even rows, and an uncut long order.
Eight Kitchen baselines were regenerated, and `kitchen-en-1920x1080.png` and
`kitchen-ne-1920x1080.png` were reviewed: the row runs from 207px to 1887px, and
no text is cut in either language. With two waiting orders the area below the row
stays empty, because the board shows one row and invents no content; that is the
data, not the composition.

## Method and coverage (re-issue)

- Screens: all seven in `ViewId`, plus the customer board, at 900×600, 1024×700,
  1366×768 and 1920×1080, in English and Nepali.
- Evidence: the 56 committed PNGs under `src/test/resources/ui/baseline/`, the
  test reports under `target/surefire-reports/`, and the two images reviewed by
  eye for this re-issue.
- Not covered: hover, pressed and focus states as pixels (gated in CSS and code),
  the FileChooser, a real second monitor, window title bars, and OS scaling above
  100%.

## The 2026-12-09 findings (record)

What follows is the first review, kept as written. Each heading now carries the
status from the table above.

## Severity

| Level | Meaning |
| --- | --- |
| S1 Blocker | Breaks the premium claim or the core workflow. Fix before any investor or client demo. |
| S2 Major | Clearly visible inconsistency or lost information. Fix in the first polish pass. |
| S3 Minor | Detail that a careful reviewer notices. Fix before release. |

---

## 1. Layout and composition

### V-01 · S1 · POS uses less than half of the screen
`PosView.java:122-130`, `PosView.java:285`
The product grid is a `TilePane` with `prefColumns(4)`, `prefTileWidth(140)` and
`prefTileHeight(88)`. With the 370px cart, 1024px shows **2 columns**, 1366px shows
**4 columns in the top-left corner**, and 1920px still shows 4 columns while more
than 1000px stays empty. Twelve products need scrolling on a 1366 desktop.
**Fix:** compute columns from available width (`Math.floor(width / 180)`), let tiles
grow, and set a minimum of 3 columns at 900px. Use the vertical space for rows of
cards. Target: all 12 demo products visible at 1024×700 without scrolling.

### V-02 · S1 · Cash is one small card in a large empty page
`CashView.java:116-125`, `CashView.java:138`
The session card is 560px wide and about 200px tall in an 800×620 area. The rest is
empty warm mist. The only action, "Close session…", is a small default button.
**Fix:** make Cash a two-column operations screen: session status and actions on
the left; expected cash, orders in session, last close and a session list on the
right. Give "Close session" a clear primary or destructive treatment.

### V-03 · S2 · Settings is a single 660px column with a full-width save bar
`SettingsView.java:131`, `SettingsView.java:191-210`, `SettingsView.java:367-378`
Sections stack in one column; the viewport cuts the third card at 700px height; the
save bar sits at the far left under the form with empty space to its right.
**Fix:** two-column grid at ≥1100px (Business + Payments | Display + Backup), keep
the save bar aligned to the form width, and show an unsaved-changes state.

### V-04 · S2 · Reports leaves a blank lower half
`ReportsView.java:124-126`, `ReportsView.java:235`
Four KPI tiles and a five-row table fill the top 60%. The table then stretches with
seven empty striped rows.
**Fix:** cap the payment table height to content, and use the lower area for the
insight an investor expects: sales by day (sparkline or bars), top items, unpaid
amount. Do not leave a blank surface.

### V-05 · S2 · Kitchen shows two cards per row at 1024 and leaves a gap
`KitchenView.java:68-71`
Fixed 300px tiles with 14px gaps give 2 columns at 1024 (928px needed for 3) and
leave ~190px empty on the right. Cards do not grow with the window.
**Fix:** responsive tile width (min 300, grow to fill), 3 columns at 1024, and a
clear pending/preparing grouping.

### V-06 · S2 · The customer board does not scale to its screen
`BoardWindow.java:58`, `BoardWindow.java:112-115`, `app.css:628`
The single-monitor board is fixed at 900×580 and tokens are fixed at 88px. On a
1080p or 4K TV the board looks small and lost.
**Fix:** scale the token type from screen size (for example `min(width/8, 180)`),
use a responsive column count, and add the branch name and a clock for a real
"ready board" feel.

### V-07 · S2 · Tables stretch with empty striped rows
`app.css:430-438` (`OrdersView`, `MenuView`, `ReportsView`)
After the last row, Tables continue with alternating rows to the bottom of the
pane. Orders at 1366 shows about 8 empty rows; Menu shows about 8; Reports about 7.
It reads as missing data, not as whitespace.
**Fix:** wrap tables in a content-height container (`setFixedCellSize` plus pref
height = header + rows, up to a max), or replace blank rows with one calm filler
surface.

### V-08 · S3 · Menu panes end at different heights
`MenuView.java:146`, `MenuView.java:191`
The category pane and item pane differ by ~5px at the bottom.
**Fix:** equal row constraints; align both panes to the same height.

### V-09 · S3 · Field widths ignore content
`SettingsView.java:367-378`, `ReportsView.java:143-144`
A 630px-wide input for "03:30" and 140px ISO date pickers with a default calendar
button.
**Fix:** size short fields to content, use a 320–420px control column, and style the
DatePicker popup and button.

---

## 2. Typography and localization

### V-10 · S1 · Nepali does not use the bundled font
`ui/fonts/*` contains Latin IBM Plex only; `Strings` and `app.css` load
`IBM Plex Sans` / `IBM Plex Mono` with no Devanagari face.
Every Nepali label therefore renders in a system fallback (Nirmala UI on Windows).
Consequences seen at 1024×700: rail labels have different stroke weight and width
from the English labels; the 22px Nepali titles look lighter than Latin titles; the
`रू` in `रू 470.00` is not mono and breaks the numeral rhythm.
**Fix:** bundle IBM Plex Sans Devanagari (or Noto Sans Devanagari) and set an
explicit fallback chain: `"IBM Plex Sans", "IBM Plex Sans Devanagari", "Noto Sans
Devanagari"`. Add a mono fallback for `रू`. Then check titles, chips and totals at
1024 and 1366 in Nepali.

### V-11 · S2 · Nepali copy breaks awkwardly
`messages_ne.properties`, POS save hint; Reports KPI label "निष्कासित आदेश"
The POS save hint wraps to three lines and leaves a single danda (`।`) on its own
line at 1024. The Reports header string is long enough to crowd the Demo chip.
**Fix:** shorten to one short sentence; review every Nepali string at 900px and
1024px width; allow the chip to wrap as a unit, not split.

### V-12 · S2 · Mixed-script demo catalog
Seeded/real menu names and category names are English inside the Nepali UI
(`Momo`, `Snacks`, `Chicken Steam Momo`).
**Fix:** for the demo, ship a bilingual sample catalog. For the product, allow a
Nepali display name per item. Do not machine-translate business data silently.

### V-13 · S2 · Money grouping is not Nepali
`Money.java:24-28` uses `%,d` (Western grouping: `123,456`). Nepali convention is
lakh grouping (`1,23,456`).
**Fix:** format with an explicit Nepali grouping rule when the locale is `ne`, and
add a unit test with ₹1,23,456.00.

### V-14 · S3 · Item names truncate inside fixed cards
`PosView.java:126-130`, `PosView.java:236-248`; also `OrdersView` items column and
`MenuView` name column.
"Chicken Steam Momo (10 pcs) with Chutney" becomes "Chicken Steam Momo (10 pcs)…".
Kitchen shows "1× Chicken Steam Momo (10 pcs) with …".
**Fix:** in Kitchen and Menu, never truncate: wrap to two lines and grow the card or
row. In POS, give the name two wrapped lines and keep the price pinned to the
bottom. Add a tooltip only as a supplement, not as the only access to the text.

### V-15 · S3 · Prices jump between cards
`PosView.java:236-248`
In a row of cards, a two-line name pushes its price down; one-line cards keep the
price higher. The row looks misaligned.
**Fix:** bottom-align the price in every card and give the card a fixed internal
grid (name area, price area).

### V-16 · S3 · Order numbers are mono in one place and sans in another
`OrdersView.java:138` sets mono; `KitchenView.java:120` uses `.hint` only.
**Fix:** one `.mono-secondary` style for order numbers everywhere (Orders, Kitchen,
dialogs, receipt preview).

---

## 3. Colour and contrast

Measured against the rule in `wiki/design.md`: text contrast ≥ 4.5:1.

### V-17 · S1 · White on herb green fails contrast
`app.css:346-355` (Save order), `app.css:525-535` (Mark ready, Complete),
`app.css:65-72` (selected rail), `app.css:588-597` (Kitchen Ready),
`app.css:108-115` (selected language).
`#FFFFFF` on `#89966A` = **3.2:1**. This is the primary action colour, so the most
important text on every operational screen is below AA.
**Fix:** darken the primary surface to about `#5E6B44` (≈5.1:1 with white) or use
graphite text on the current green. Keep `#89966A` for tints, borders and accents.

### V-18 · S1 · Demo chip fails contrast
`app.css:141-148`: `#D9683B` on `#F7E3D9` = **2.8:1** at 11px bold. It is the
marking that tells staff the data is not real, so it must be readable.
**Fix:** use `#9C4526` text on `#F6E1D7` (≈5.2:1) or graphite text on the tint.

### V-19 · S2 · Muted text is marginal on the warm background
`app.css:150-154`, `#6E7268` on `#F3F1E9` = **4.4:1**, used for Kitchen's empty
message, hints and captions.
**Fix:** darken muted ink to `#5F6359` (≈5.1:1) or use it only on Paper.

### V-20 · S2 · Disabled controls become unreadable
`app.css:180-182`, `app.css:537-539`, `app.css:560-562` use `opacity: 0.45`.
Disabled item cards ("Fried Momo") and disabled action buttons drop to about
1.6:1. Users cannot read what is unavailable or why.
**Fix:** use a disabled surface and ink pair (for example `#F1EFE7` background,
`#9A9D93` text) that keeps about 3:1 for the label, and show the reason inline.

### V-21 · S3 · Status and destructive colours bypass tokens
`app.css:493-523`, `app.css:547-549`, `#fbfaf5`, `#f2d4c6`, `#a33b2a`.
`wiki/design.md` gives the exact status table, but those values are repeated as raw
hex in rules and one hover colour is invented.
**Fix:** add status and danger tokens at `.root`, and remove the unused `-ui-warn`.

### V-22 · S3 · Borders are almost invisible
`app.css:430-433`: `#DCD8CA` on `#FFFEFB` = **1.4:1**. Row separators and card
borders disappear on low-quality canteen monitors.
**Fix:** use a slightly stronger line (`#CFCABA`, ≈1.6:1) or rely on row spacing
plus a stronger header rule.

---

## 4. Components and consistency

### V-23 · S1 · Dialogs ignore the design language
All eight dialog and alert sites, for example `OrdersView.java:351-370`,
`CashView.java:230-249`, `MenuView.java:457-463`, `SettingsView.java:304-310`.
The captured cancel dialog uses the system font, default grey surface, square
corners and a blue glass primary button. It looks like a different product.
**Fix:** apply the app stylesheet to every `DialogPane` (or add a shared
`Dialogs` factory) and style: surface, radius 10, font, field, header weight,
button hierarchy, focus ring. Use the destructive tint for cancel, not blue.

### V-24 · S1 · Menu and Cash use default JavaFX buttons and fields
`MenuView.java:64-69`, `MenuView.java:496-500` (no `button` style class);
`CashView.java:111-116` and `CashView.java:156-164` (`.cash-open`, `.cash-close`,
`.cash-float` have no CSS rule).
The Menu action rows and Cash's open/close controls render with Modena styling:
different radius, grey gradient, smaller text. This is visible at 1024 and 1366.
**Fix:** give every button the base `button` class, then add semantic classes.
Give every text input the `text-field` class. Add a CSS contract test that fails on
an unclassed `Button` or `TextField` in a screen.

### V-25 · S1 · Two green primary buttons in one action bar
`OrdersView.java:222-238` — "Mark ready" and "Complete" are both
`action-primary`; one is usually disabled at 45% opacity. On a selected pending
order the pair looks like two competing CTAs, one broken.
**Fix:** one primary per state: "Mark ready" for pending/preparing, "Complete" for
ready. The inactive one becomes quiet with a visible reason, not a pale green slab.

### V-26 · S2 · The same choice has two selected styles
Rail language switch: green fill (`app.css:108-115`). Settings language:
black fill (`app.css:470-474` via `.filter-button:selected`).
**Fix:** use one selected treatment for language and filters, and one separate
treatment for primary actions.

### V-27 · S2 · Filters, payment chips and actions share three different shapes
Payment chips: radius 6, ink fill when selected. Order filters: radius 6, ink fill.
Category tabs: radius 8, paper fill with green border and bold. Actions: radius 8,
green fill. Four "selected" languages.
**Fix:** define a component set: segmented control (filters, payment, categories)
and action button (primary/secondary/quiet/destructive). Use one selected style.

### V-28 · S2 · The checkbox columns look editable but are read-only
`MenuView.java:516-524` (`CheckBoxTableCell`). Users will click to toggle
availability; nothing happens. In the selected row the checkbox turns grey and
looks disabled.
**Fix:** show read-only status as a text chip ("Available" / "Hidden"), or make the
checkbox a real toggle with the service call and an undo.

### V-29 · S2 · Grid, focus and selection are not distinguishable
`app.css:430-438`: row hover and row selected use the same `-ui-accent-soft`. There
is no pressed state for any button (`:pressed` appears nowhere). There is no
`:focused` style for buttons, toggles, tabs or nav entries; only `.text-field` and
`.order-search` define focus.
**Fix:** distinct hover, pressed and selected states; one visible focus ring on all
interactive elements; keyboard focus must be obvious on the rail, cards, chips and
tables.

### V-30 · S2 · Hover makes every secondary button green
`app.css:184-187`: `.button:hover` changes background to pale green and border to
herb green, including neutral actions. Combined with no press state, the UI feels
like it only has "hover". Muted buttons become louder than the primary action.
**Fix:** hover = border darkens or surface warms by one step; reserve green fill for
the primary.

### V-31 · S2 · Inconsistent icon presence
`OrdersView.java:112-120` (Reprint, Announce, Customer board have icons);
`ReportsView.java:112-119` (Export CSV has none); `SettingsView` save has none;
Kitchen actions have none. Design says icons accompany text labels where used; the
current mix looks accidental.
**Fix:** set a rule: navigation, destructive and header actions carry icons; form
actions do not. Apply it everywhere.

### V-32 · S3 · Button label grammar is inconsistent
`messages.properties`: "Save order", "Complete", "Mark ready", "Ready" (Kitchen),
"Cancel order", "Save settings", "Open session", "Close session…".
**Fix:** verb + object for actions ("Mark ready", "Complete order"), same verb in
Orders and Kitchen. Use the ellipsis only for actions that open a dialog; remove it
from "Close session…" only if it stops opening a dialog.

### V-33 · S3 · Dialog buttons have two meanings for "Cancel"
`OrdersView.java:344-356`: the confirm button is "Cancel order" and the dismiss
button is "Cancel". Next to each other, this is a trap.
**Fix:** destructive confirm "Cancel this order"; dismiss "Keep order". Use the
same pattern in Cash ("Close session" / "Keep open").

### V-34 · S3 · Dialog ownership is inconsistent
`MenuView.java:382-386` and `MenuView.java:468-475`, `PosView.java:598-601`,
`CashView.java:362-366` do not call `initOwner`; others do. On Windows the
unowned dialog can open behind the app and is not centred on it.
**Fix:** one dialog factory that always sets the owner and a 380px minimum width.

### V-35 · S3 · Tooltips are the only explanation for disabled hardware actions
`OrdersView.java:121-127`, `SettingsView.java:387-395`. "Available after the
hardware step" appears only on hover, which keyboard and touch users do not get.
**Fix:** add a short inline note under the disabled group, or a "Not built yet"
chip next to each disabled control.

---

## 5. States: empty, loading, error

### V-36 · S1 · Empty kitchen is one grey sentence
`KitchenView.java:84-92`; evidence `kitchen-empty-en-1024x700.png`.
The screen is 1024×700 of warm mist with 12px text under the title.
**Fix:** a centred empty state: large icon, one-line heading ("No orders are
waiting"), one sentence ("New orders appear here when they are saved on the POS"),
and a quiet link to POS.

### V-37 · S1 · Empty POS cart is one line at the top of a tall panel
`PosView.java:252-256`; evidence `pos-empty-en-1024x700.png`.
The cart shows "The cart is empty. Pick an item on the left." at the top, a giant
`Rs 0.00` at the bottom, and a large blank surface between.
**Fix:** centred empty cart with a small basket icon, a two-line instruction, and a
shortcut hint. Keep the total and Save area anchored, but visually quiet.

### V-38 · S1 · Empty reports contradict themselves
`ReportsView.java:200-240`; evidence `reports-empty-en-1024x700.png`.
The hint says "No orders in this range yet", then the table lists five payment
methods at zero and seven blank striped rows. Figures show `0` and `Rs 0.00`.
**Fix:** hide the payment table when there are no orders; show the KPI zeros with a
muted tone and one empty block with a "Go to POS" action. Optionally offer "Show
last 7 days".

### V-39 · S2 · Empty and no-match orders share a small centred sentence
`OrdersView.java:274-286`; evidence `orders-empty-en-1024x700.png`.
The table keeps its header, shows a 240px blank area with 12px text, and leaves
three disabled buttons at the bottom. "No active orders yet" and "No orders match
this filter" look the same and give no next step.
**Fix:** a designed empty block with icon, heading and one action: "Save an order on
the POS" for the true empty case, "Clear filters" for the no-match case.

### V-40 · S2 · No loading state anywhere
`PosView.java:163-177`, `MenuView.java:289-302`, `ReportsView`, `CashView.java:64-74`.
Data loads off the FX thread; until it arrives the content is blank. The 350ms
blank item grid is visible on a slow disk.
**Fix:** skeleton cards for the POS grid, skeleton rows for tables, and a small
"Loading…" line with the spinner for cards. Never show an empty-state message while
a load is in flight.

### V-41 · S2 · "Saving" is only a disabled button
`PosView.java:509-512` and `SettingsView.java:260-262`: the button fades to 45%.
Design asks for progress near the action.
**Fix:** change the label to "Saving…" and show a small indeterminate bar or
spinner in the button; keep the width fixed.

### V-42 · S2 · Action success is silent on Orders and Kitchen
`OrdersView.moveTo` re-renders; `KitchenView.moveTo` silently re-renders. A card
just disappears.
**Fix:** a short local confirmation ("Order 004 marked ready") with an undo for
non-destructive transitions, as `wiki/design.md` asks.

### V-43 · S3 · CANCEL reason is asked for and then discarded
`OrdersView.java:333-370`: the reason is validated, then `moveTo(CANCELLED)` drops
it; nothing persists it. Users believe they recorded a reason.
**Fix:** either store it in the demo order and show it in a details panel, or state
plainly that the demo does not save it. Do not ask for data you ignore.

### V-44 · S3 · No inline validation summary in Settings
`SettingsView.java:250-270`: one status line at the bottom; the offending field is
only focused. With the form scrolled, the message can be off-screen.
**Fix:** show the error under the field plus a summary near Save.

---

## 6. Motion and micro-interactions

### V-45 · S1 · There are no transitions in the product
`app.css` contains no `-fx-transition` (JavaFX has no CSS transitions, so this
needs code); screen swaps in `Shell.select` replace the centre instantly; the token
card appears and disappears with no fade; board tokens snap to green.
**Fix:** 120–180ms fades/slides for view changes, a scale-and-fade for the token
card, and a fade for the board highlight. Respect a "reduce motion" setting. Keep
durations short; this is an operations tool.

### V-46 · S2 · No pressed feedback
No `:pressed` rules and no scale/colour change on click for cards, chips or
actions. On a touchscreen this feels dead.
**Fix:** a 1px inset or a 2% darken on press, consistent across buttons, chips and
cards.

### V-47 · S2 · Hover is not used for discovery
Nothing reveals the cart row's select-for-quantity behaviour, the F1–F5 payment
keys, the digit quick-add, or Ctrl+Enter. Hover on a cart row highlights it but
does not explain selection.
**Fix:** show keyboard hints on the relevant controls (for example a small `F1`…
`F5` badge on each payment chip and `Ctrl+↵` on Save) and a one-line shortcut
legend at the bottom of the POS.

### V-48 · S3 · Token overlay disappears after 2 seconds with no trace
`PosView.java:485-500`. If the cashier looks away, the token is gone.
**Fix:** keep the last token visible in the cart header until the next order, and
add a subtle "last order" line. Keep the large overlay for 2 seconds as the
celebration.

---

## 7. Copy and content

### V-49 · S2 · "All active" is an awkward filter label
`messages.properties:111`. It mixes scope and state. "All" is enough because the
screen only shows active orders.
**Fix:** "All", and put "Active orders only" in a subtitle or hint.

### V-50 · S2 · Same action, four names
"Customer board" (Orders), "Show customer board" (Settings), "Open board" in code.
"Ready" (Kitchen) vs "Mark ready" (Orders). "Close session…" vs "Close cash
session".
**Fix:** a copy table with one canonical label per action and per object.

### V-51 · S2 · The Demo chip competes with destructive colour
`app.css:141-148` uses the same orange family as delete/cancel.
**Fix:** give demo marking a neutral graphite/outline chip, and keep orange only for
destructive and attention actions.

### V-52 · S3 · Errors have no recovery action
For example "Could not load the menu. Try again." (`Messages`) but there is no
Retry button; "Something went wrong. Try again." is generic.
**Fix:** add a Retry action to load failures, and name the failed object in every
message. Keep the tone plain.

### V-53 · S3 · Hint text does the work of a subtitle
The POS header is only "POS" + chip. There is no session state, business date,
cashier or branch — the four things a counter operator needs at a glance.
**Fix:** a compact header line: business date, session state ("Open · 09:15"),
operator. This also removes the need for the save hint to explain the demo.

### V-54 · S3 · Empty Nepali save hint ends with an orphan danda
`messages_ne.properties` `pos.save.hint` at 1024px.
**Fix:** shorten the sentence, and set `-fx-text-alignment: left` with a wider
label or smaller type.

---

## 8. Accessibility and keyboard

### V-55 · S1 · Contrast failures (see V-17 to V-20) block AA compliance
Primary buttons, selected navigation, the Demo chip and disabled text all fail.
**Fix:** retune the colour pairs and add an automated contrast test for the token
pairs in `app.css`.

### V-56 · S2 · Quantity steppers are 28×28px
`app.css:287-296`; design asks for 40px minimum interactive rows in dense areas.
On a touchscreen or for a hurried cashier these are hard to hit.
**Fix:** 32px minimum visual, 40px hit area (padding or a transparent overlay).

### V-57 · S2 · Keyboard focus is invisible on most controls
`app.css` has focus styles only for `.text-field` and `.order-search`. Rail
buttons, category tabs, item cards, payment chips, filters, table actions and
dialogs rely on default behaviour, and dialogs show the default blue ring.
**Fix:** a two-tone focus ring (ink 2px + paper 1px offset) on every focusable
control, visible on paper and on the dark rail.

### V-58 · S2 · No accessible names or label links
Labels are not linked to fields (`Label.setLabelFor`), icon buttons rely on tooltips,
and tables have no accessible summary. Screen readers will read "text field" without
the field name.
**Fix:** set `labelFor` on every field, add `accessibleText` to chips and status
cells, and test with a screen reader.

### V-59 · S3 · Shortcut discovery is limited
`Shell.installShortcuts` implements Ctrl+1–7, Ctrl+F, Ctrl+Enter and F1–F5, but the
UI mentions none of them.
**Fix:** a shortcuts panel in Settings plus inline key badges (see V-47).

### V-60 · S3 · Tables sort without affordance or sense
`OrdersView` and `ReportsView` columns are sortable by default (Menu disables them).
Sorting the Reports amount column sorts `"Rs 1,000.00"` as text; sorting by token
sorts `"004"` as text; the current token-descending order is lost with no indicator.
**Fix:** make only meaningful columns sortable, sort numeric columns numerically,
and show the active sort. Or disable sorting everywhere until it is a designed
feature.

---

## 9. Brand and premium perception

### V-61 · S2 · The wordmark is plain text with no mark
`Shell.java:171-174`. "Tiffinly" in bold white is the only brand element. There is
no symbol, no lockup, no version, no branch, no support or about entry.
**Fix:** a small mark (steam bowl or token glyph) plus a locked wordmark, a divider,
and a quiet footer with version and branch. Keep it in the rail, not in the content.

### V-62 · S2 · No topographic hierarchy on the screen
Every view header is title + chip. There is no eyebrow, subtitle, count or context.
Reports has no date range shown as a sentence; Kitchen has no "3 waiting" count.
**Fix:** add a secondary line per screen: "4 active orders · today",
"3 waiting · oldest 12 min", "Today · 8 Dec 2026".

### V-63 · S3 · The rail has no active-area grouping
Seven equal entries; POS and Kitchen (the priority screens) have no visual priority
in the rail. The lower language switch floats alone.
**Fix:** group Sell (POS, Orders, Kitchen) and Manage (Menu, Cash, Reports,
Settings) with small section captions, and pin Settings to the bottom.

### V-64 · S3 · The customer board has no customer-facing context
`BoardWindow.java:119-122`: only a title and a Demo chip. No branch name, no clock,
no "collect at counter" line, no animation.
**Fix:** branch name top-left, clock top-right, "Please collect your order" line,
and a soft highlight animation.

### V-65 · S3 · No window-level polish
The stage title is always "Tiffinly"; no per-screen title, no app icon, no minimum
content guard beyond 900×600.
**Fix:** set the stage title per screen ("Tiffinly — POS"), add a window icon, and
test at 125% and 150% Windows scaling.

---

## 10. Per-screen summary

| Screen | What is good | What must change first |
| --- | --- | --- |
| Shell | Calm rail, clear icons, good type scale | Brand mark, grouping, focus rings, selected-state contrast, per-screen context |
| POS | Strong cart hierarchy, mono total, fast flow | Grid responsiveness, card truncation, empty cart, invisible shortcuts, session status |
| Orders | Readable table, good status chips, filters | Blank striped rows, two primary actions, empty state, silent success, cancel dialog copy |
| Kitchen | Big tokens, clear card identity | Fixed 2-column grid, truncated items, silent actions, empty state, order-number style |
| Menu | Clear two-pane model | Default controls, read-only checkboxes, button wall, header alignment, table fill |
| Cash | Simple, honest session card | Composition (one card in a void), default controls, action hierarchy, no session history |
| Reports | Clear KPIs, ISO dates, mono amounts | Empty contradiction, blank lower half, header alignment, no visualization, sortable strings |
| Settings | Complete, honest disabled states | One-column layout, default controls, wide fields, save-bar placement, inline validation |
| Board | Bold token focus, warm surface | Fixed scale, no clock/branch, no transition, sparse at 1080p+ |
| Dialogs | Plain language | Complete restyle, button semantics, ownership, destructive colour |

---

## 11. Recommended order of work

### Pass A — Foundations (before the next demo)
1. Fix contrast tokens (V-17, V-18, V-19, V-20) and add a contrast test.
2. Restyle all dialogs and give every control the base classes (V-23, V-24, V-34).
3. Make the POS grid responsive and readable (V-01, V-14, V-15).
4. Add focus, hover, pressed and selected states (V-29, V-30, V-57).
5. Fix the empty states for POS, Orders, Kitchen, Reports (V-36 to V-39).

### Pass B — Composition and trust
6. Rebuild Cash, Settings and Reports layouts (V-02, V-03, V-04).
7. One primary action per region; one label per action (V-25, V-32, V-33, V-50).
8. Loading states and visible save progress (V-40, V-41).
9. Local confirmations and undo (V-42, V-43).
10. Nepali font and copy pass (V-10, V-11, V-13, V-54).

### Pass C — Premium finish
11. Short motion system and token reveal (V-45 to V-48).
12. Brand mark, rail grouping, screen context lines (V-61 to V-63).
13. Responsive board and window polish (V-06, V-64, V-65).
14. Keyboard hints and shortcut reference (V-47, V-59).
15. Accessibility pass: labels, targets, table semantics, screen reader (V-55 to V-60).

## 12. Definition of done for "premium"

- Every screen is composed at 900×600, 1024×700, 1366×768 and 1920×1080 with no
  dead zone larger than one card.
- No control uses a JavaFX default skin: buttons, inputs, choice boxes, spinners,
  date pickers, checkboxes, dialogs, scrollbars and tooltips.
- Every interactive element has visible hover, pressed and focus states.
- Every empty, loading and error state has an icon or heading, a sentence and a next
  action.
- Every text pair passes 4.5:1; every selected-state label passes 4.5:1.
- English and Nepali both use one bundled type family and the same hierarchy.
- One primary action per screen region; one label per action across screens.
- A screen change, token reveal and board highlight each have a short, consistent
  transition.
- A first-time user can find the primary action, the current state and the next step
  on every screen within three seconds.
