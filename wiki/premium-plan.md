# Premium plan: from 5.5 to 10

Companion to [the visual audit](visual-audit.md). That page lists the 65 findings
(V-01 to V-65). This page turns them into a plan with gates. It changes no product
rule and no behaviour; it changes how the product looks, speaks and responds.

## What "10 out of 10" means here

A score out of ten is an opinion, so this plan replaces the opinion with tests.
Tiffinly reaches 10 when all of these are true and a fresh reviewer agrees:

1. **All 65 findings are closed** and the audit is re-run with new evidence.
2. **Two automated gates pass:** every colour pair meets its contrast target, and
   every control in every screen has an approved style class.
3. **Four visual baselines pass:** 900×600, 1024×700, 1366×768 and 1920×1080, in
   English and Nepali, with no dead zone larger than one card and no clipped text.
4. **The interaction gate passes:** every interactive element has hover, pressed,
   focus and disabled states, and every async action shows progress.
5. **The state gate passes:** every screen has designed empty, loading, error and
   success states, each with a next action.
6. **The language gate passes:** both languages use one bundled family, one
   hierarchy, correct money grouping and no orphan punctuation.
7. **The keyboard gate passes:** the full cashier flow works without a mouse, with
   visible focus and on-screen shortcut hints.
8. **A first-time user finds the primary action, current state and next step on
   every screen within three seconds** (five-user check, 4 of 5 succeed).

If one gate fails, the score is not 10. This prevents "looks better" from replacing
"is finished".

## Target scorecard

| Area | Now | Target | The single proof |
| --- | --- | --- | --- |
| Brand and identity | 6 | 10 | Mark + wordmark + branch/version footer; consistent on every screen |
| Layout and composition | 4 | 10 | 12 products visible at 1024; no dead zone over one card at four sizes |
| Typography | 6 | 10 | One family for Latin and Devanagari; no clipped or orphaned text |
| Colour and contrast | 5 | 10 | Automated contrast test: text ≥ 4.5:1, large ≥ 3:1, borders ≥ 1.5:1 |
| Component consistency | 4 | 10 | Style-contract test: zero default-skin controls |
| States | 3 | 10 | Every screen's four states rendered in the baseline set |
| Motion | 2 | 10 | 120–180ms system, reduced-motion option, no layout jump |
| Copy and language | 6 | 10 | One label per action; copy table signed off; Nepali reviewed by a native speaker |
| Accessibility | 4 | 10 | Contrast, 40px targets, labels, focus, screen-reader pass |
| Data display | 6 | 10 | Tables fit content; numeric sort; no blank striped rows; one insight chart |

## Work packages

Each package lists the findings it closes, the files it touches, and its exit test.
The order is the order of work. Packages A–C are demo-safe; D–H are the polish that
earns the score.

### A. Foundations: tokens, type, focus (3–4 days)

| Task | Findings | Files | Exit test |
| --- | --- | --- | --- |
| Retune primary green to ≥ 4.5:1 with white; keep `#89966A` for accents | V-17 | `app.css` | Contrast test |
| Retune demo chip and destructive text to ≥ 4.5:1 | V-18, V-51 | `app.css` | Contrast test |
| Darken muted ink; add disabled surface/ink pair | V-19, V-20 | `app.css` | Contrast test |
| Add status and danger tokens; remove raw hex and unused `-ui-warn` | V-21, V-22 | `app.css` | Token lint |
| Add focus ring (ink 2px + paper 1px) on every focusable control | V-29, V-57 | `app.css` | Keyboard walk; snapshot |
| Add hover, pressed and selected states that differ | V-29, V-30, V-46 | `app.css` | State snapshot sheet |
| Bundle IBM Plex Sans Devanagari; add font fallback chains | V-10 | `fonts/`, `Fonts.java`, `app.css` | Nepali render at 4 sizes |
| Contrast unit test that parses the token block | V-17 to V-20, V-55 | new `ContrastTest` | Test fails on a bad pair |

Exit: contrast gate and focus gate pass; the state sheet shows four distinct states
on button, chip, card, row and input.

### B. One control system (3–4 days)

| Task | Findings | Files | Exit test |
| --- | --- | --- | --- |
| Give every button the base `button` class, then a semantic class | V-24, V-27 | `MenuView`, `CashView`, `SettingsView` | Style-contract test |
| Give every input the `text-field` class | V-24, V-09 | `CashView`, `SettingsView`, dialog forms | Style-contract test |
| Style ChoiceBox, Spinner, CheckBox, DatePicker, ScrollBar, Tooltip | V-24, V-09, V-28 | `app.css` | Component sheet snapshot |
| One segmented control for filters, payment and categories | V-26, V-27 | `app.css`, four views | Component sheet snapshot |
| One table wrapper: header alignment, 40px rows, content height, no blank stripes | V-07, V-08, V-60, V-29 | new `ui/component/DataTable`, views | Orders/Menu/Reports baseline |
| Read-only status as a chip, not a checkbox | V-28 | `MenuView` | Click test: no false affordance |
| Shared empty-state component: icon, heading, sentence, action | V-36 to V-39 | new `ui/component/EmptyState` | Four baselines |
| Shared skeleton and inline progress components | V-40, V-41 | new `ui/component` | Slow-load run |
| One dialog factory: owner, width, app stylesheet, button order, destructive tint | V-23, V-33, V-34 | new `ui/component/Dialogs`; 8 call sites | Dialog sheet snapshot |
| One order-number style everywhere; one icon rule for header and destructive actions | V-16, V-31 | `app.css`, `OrdersView`, `KitchenView`, `ReportsView` | Orders/Kitchen/dialog snapshots |
| Style-contract test: fail on an unclassed `Button`/`TextField` in a view | V-24 | new `StyleContractTest` | Test fails on a planted control |

Exit: no default JavaFX skin is visible in any screen or dialog; the component
sheet has one example of every control in every state.

### C. Composition: the four weak screens (4–5 days)

| Task | Findings | Files | Exit test |
| --- | --- | --- | --- |
| Responsive POS grid: 3 columns at 900–1024, grow to 5+ at 1366+, price pinned to card bottom, two-line names | V-01, V-14, V-15 | `PosView` | 12 items visible at 1024 |
| POS context header: business date, session state, operator; last token line | V-53, V-48 | `PosView` | Header snapshot EN/NE |
| Cash two-column operations layout: status/actions, expected cash, session list, last close | V-02 | `CashView` | Cash baseline at 3 sizes |
| Settings two-column grid; content-width fields; save bar aligned; unsaved marker | V-03, V-09, V-44 | `SettingsView` | Settings baseline at 3 sizes |
| Reports: content-height table, hide table when empty, one trend visual, cap content width | V-04, V-38, V-07 | `ReportsView` | Reports baseline at 3 sizes |
| Kitchen responsive grid and full item text | V-05, V-14 | `KitchenView` | Kitchen baseline at 3 sizes |
| One primary action per region: Orders shows Mark ready or Complete by state, never both | V-25 | `OrdersView`, `app.css` | Orders state sheet |

Exit: at 1024×700 no screen has a dead zone larger than one card; all 12 demo
products are visible on POS; no item name is truncated in Kitchen or Menu.

### D. States and feedback (3 days)

| Task | Findings | Files | Exit test |
| --- | --- | --- | --- |
| Designed empty states: POS cart, Orders (empty and no-match), Kitchen, Reports, Menu | V-36, V-37, V-38, V-39 | views + `EmptyState` | Four baselines |
| Loading skeletons for POS grid, Menu, Reports, Cash | V-40 | views | Throttled-load run |
| "Saving…" label plus progress in Save and Settings | V-41 | `PosView`, `SettingsView` | Slow-save run |
| Local success confirmation with undo for status changes | V-42 | `OrdersView`, `KitchenView` | Manual run |
| Error messages name the object and offer Retry | V-52 | bundles, views | Error-state sheet |
| Persist or clearly discard the cancel reason | V-43 | `OrdersView`, `orders` history | Cancel reason saved with the status change |
| Inline field errors plus a summary near Save | V-44 | `SettingsView` | Bad-input run |

Exit: every screen has empty, loading, error and success states in the baseline
set; no action completes silently.

### E. Language and copy (3 days)

| Task | Findings | Files | Exit test |
| --- | --- | --- | --- |
| Nepali font fallback and mono fallback for `रू` | V-10 | fonts, `app.css` | Nepali baseline 4 sizes |
| Rewrite long Nepali strings; remove orphan danda; check at 900px | V-11, V-54 | `messages_ne.properties` | String-length test |
| Nepali lakh grouping in `Money` | V-13 | `Money`, `MoneyTest` | `₹1,23,456.00` test |
| Bilingual demo catalog | V-12 | demo seed | Nepali screenshot |
| Copy table: one label per action, verb + object, ellipsis rule | V-32, V-50 | bundles | Review sign-off |
| Fix "All active" and other awkward labels | V-49 | bundles | Review sign-off |
| Fix two meanings of "Cancel" in confirmation dialogs | V-33 | bundles, dialogs | Dialog sheet |

Exit: a native Nepali speaker approves every string; no text clips or orphans at
900px; money grouping is correct in both languages.

### F. Motion and micro-interactions (3 days)

| Task | Findings | Files | Exit test |
| --- | --- | --- | --- |
| Motion tokens: 120ms fast, 180ms base, ease-out | V-45 | new `ui/motion/Motion` | Review |
| View change fade/slide (no layout jump) | V-45 | `Shell` | Recording |
| Token card scale + fade in, fade out; keep last token visible | V-45, V-48 | `PosView` | Recording |
| Board highlight fade | V-45 | `BoardWindow` | Recording |
| Pressed feedback on every control | V-46 | `app.css` | State sheet |
| Shortcut badges and a shortcut legend | V-47, V-59 | `PosView`, `OrdersView`, Settings | Keyboard walk |
| Reduced-motion setting; all animations respect it | V-45 | `SettingsView`, `Motion` | Toggle test |

Exit: no screen swap or token reveal is instant; no animation runs when reduced
motion is on; no animation moves a button away from the pointer.

### G. Brand and responsive finish (3–4 days)

| Task | Findings | Files | Exit test |
| --- | --- | --- | --- |
| Brand mark + wordmark + branch/version footer in the rail | V-61 | `Shell`, asset | Rail snapshot |
| Rail grouping (Sell / Manage) with Settings pinned | V-63 | `Shell` | Rail snapshot |
| Screen context lines (counts, range, oldest order) | V-62 | views | Screen snapshots |
| Board scale from screen size; branch name; clock; collect instruction | V-06, V-64 | `BoardWindow`, `app.css` | 1080p and 4K render |
| Window title per screen and app icon | V-65 | `TiffinlyApplication`, `Shell` | Window check |
| Responsive checks at 125% and 150% Windows scaling | V-01 to V-09 | all views | Manual matrix |

Exit: the product reads as one brand at every size; the board is legible from
3 metres on a 1080p TV.

### H. Accessibility and release gates (3 days)

| Task | Findings | Files | Exit test |
| --- | --- | --- | --- |
| 40px hit areas for steppers and chips | V-56 | `app.css` | Measure |
| `labelFor` on every field; accessible text on chips and status | V-58 | views | Screen-reader run |
| Numeric column sorting only, or sorting disabled | V-60 | `OrdersView`, `ReportsView` | Sort test |
| Inline reasons for disabled hardware actions | V-35 | `OrdersView`, `SettingsView` | Snapshot |
| Visual baseline suite: 10 screens × 4 sizes × 2 languages | all | new `VisualBaselineTest` | 80 images, reviewed |
| Five-user first-glance test | gate 8 | — | 4 of 5 succeed |

Exit: all gates 1–8 pass, the audit is re-run, and the reviewer signs the new score.

## Sequence and effort

| Sprint | Packages | Engineer-days | Demo-safe? |
| --- | --- | --- | --- |
| 1 | A + B (foundations and controls) | 6–8 | Yes |
| 2 | C (composition) | 4–5 | Yes |
| 3 | D + E (states, language, copy) | 6 | Yes |
| 4 | F + G (motion, brand, board) | 6–7 | Yes |
| 5 | H (accessibility, baselines, re-audit) | 3 | Yes |

Total: **25–29 engineer-days**, one engineer, assuming no backend work in parallel
and no new features. Add 20% for review and rework: **30–35 days**.

**Status.** Sprint 1 (packages A and B) is done on 2026-12-09: contrast tokens,
focus states, the shared control style, all eight dialogs and alerts, and the
`ContrastTest`, `StyleContractTest` and `DialogsTest` gates. The screens were
checked visually at 900×600, 1366×768 and 1920×1080 in English and Nepali. The
check fixed the cut category names on the POS at 900px and the orphan danda in the
Nepali save hint. The hover and pressed state sheet and the OS dialog title bar
still need a check. The layout findings (dead canvas at 1920px, the Settings save
bar and the POS grid) stay in Sprint 2.

Sprint 1 alone closes every contrast failure, every default-control and dialog
problem, and the font foundation. It lifts the likely score to about 7. Do it
before any investor demo even if the later sprints slip.

**Sprint 2 status.** The composition pass is done on 2026-12-09 for POS, Cash,
Settings, Reports and Kitchen. The POS grid fits 3 columns at 1024, 5 at 1366 and
6 at 1920, and all 12 demo products are visible at 1024. Cash has a two-column
session and overview layout. Settings has a two-column grid from 1100px, fields
sized to their content and a save bar aligned to the form. Reports caps its width,
sizes the payment table to its rows, hides it when empty and adds a top-items
panel. Kitchen tiles fill the row. The POS context header and the Orders
primary-action rule remain open.

**Sprint 3 status.** The state and language pass is partly done on 2026-12-09. A
shared `EmptyState` now covers the POS cart, Orders, Kitchen, Reports and Menu,
with a next action where one exists. Orders shows a local status confirmation and
an Undo button when the order rules allow the step back. Save buttons show
"Saving…". POS, Menu and Cash load errors offer Retry. The cancel dialog says the
reason is not saved. Copy fixes include "All orders" and "Keep order". Nepali now
uses the bundled IBM Plex Sans Devanagari face, in the screens and in every dialog,
and money uses lakh grouping. The POS grid, Menu tables and Cash screen show quiet
loading skeletons until their data arrives. Still open: the bilingual demo catalog,
a native-speaker copy review, and a mono fallback for `रू` (JavaFX does not support
a font-family fallback list).

**Sprint 4 status.** The motion, brand and responsive finish pass is done on
2026-12-09. A `Motion` component holds two
durations (120ms and 180ms) and one ease-out curve: screens fade in, the token card
pops in and fades out, and a new board token fades in. Pressed states add a 1px
sink and an ink border. Payment chips show their F-key, Orders shows `Ctrl+F`, and
the POS and Settings screens list the shortcuts. Settings has a Reduce motion
switch that applies at once and is stored with the other settings. The rail now
has a mark, a grouped Sell/Manage list, Settings pinned at the foot, and a branch
and version footer. The board shows the branch, a clock, a collect line and scales
for a TV versus a window. A review at 900, 1366 and 1920 in English and Nepali
found no clipped rail, navigation or board content; the board header now grows on
a TV, and a long branch name shortens with an ellipsis instead of pushing the
title or clock off screen. The TV board also held at 125% and 150% Windows scaling
(logical 1536×864 and 1280×720 on a 1080p screen, with the scale emulated by
JavaFX) with 12 tokens in English and Nepali: the header, every token and the
collect line fit with no clipping. The other screens were then checked with the
same emulation at 1024×700 and 1024×672 (the default window at 125% and 150%) and
at the full 1536×864 and 1280×720, in both languages. The first window now stays
inside the screen at 150%, and Menu item names wrap on two lines instead of ending
in an ellipsis. No control was cut off or overlapped. The window title follows the
screen, and the window icon uses the mark. Orders and Kitchen gained a count line.
Still open: the range and oldest-order parts of the context line, and the POS
session header from Sprint 2.

**Sprint 5 status.** The accessibility pass and the re-audit are done on
2026-12-10. `AccessibilityTest` now has six tests and also gates `PaymentDialog`
and `RefundDialog`: every field has a name, every payment method has text, and every
dialog button has the base style and a 40px height. All 56 baselines were compared;
the 8 Reports images changed for one reason: the `reports.refunds` key was missing,
so the refund column header was blank. It is now in both bundles. The suite is 174
tests. The first accessibility pass was written on 2026-12-09 and is kept below.
Quantity steppers and the payment, filter and language chips now have a 40px
target. Every form field has a label link, and the Demo chips, status chips, status
lines and quantity steppers have accessible names in English and Nepali. Orders and
Reports no longer sort by column, so no text-sorted money or token column is
reachable. Orders shows the hardware reason inline instead of only in a tooltip. A
new `AccessibilityTest` gates the field names, chip names, target sizes, the
disabled sort and the inline reason. The gate also checks every `ChoiceBox` field
and every `.filter-button` (Orders status, Reports range, Settings language) for a
name and a 40px target on every screen, not only POS; the two Settings choice
fields now carry accessible names. The full suite is 76 tests. The screens were
rechecked at 1024×700, 1024×672 and 1280×720 in both languages after the target
change; no control clipped or crowded.

**Visual baselines.** The suite exists as `VisualBaselineTest`: every screen at
900×600, 1024×700, 1366×768 and 1920×1080, in English and Nepali, gives 56 stored
PNGs under `src/test/resources/ui/baseline/` (2.1 MB). The test fails when more
than 0.2% of pixels differ by more than 8 levels, so anti-aliasing passes and a
moved card, clipped label or new control fails; it writes the changed image to
`target/visual-baseline/`. A deliberate change is accepted with
`./mvnw -B -ntp test -Dtest=VisualBaselineTest -Dtiffinly.baseline.update=true`.
The images were made on Windows at 100% scaling, so another platform must
regenerate them once. The full suite is 77 tests. The baselines record a large
empty area on Kitchen at 1920×1080; the grid is composed for smaller screens and
this stays an open composition item. Still open: a screen-reader run, the
five-user first-glance test, and the fresh re-audit.

## Dependencies and risks

| Risk | Effect | Response |
| --- | --- | --- |
| JavaFX CSS has no transitions | Motion must be code, not stylesheet | Build `Motion` once; no per-screen animation code |
| Devanagari font adds bundle size | Installer grows ~300KB | Accept; verify license (SIL OFL) and load time |
| DatePicker/Spinner popups are partly outside CSS control | Some default chrome remains | Style what is reachable; replace the calendar button with a Lucide icon; accept the popup |
| Table fill behaviour fights content height | Blank rows return | Use a fixed pref height plus a filler surface; test with 0, 4, 40 rows |
| Copy changes break tests | Red test suite mid-sprint | Update bundle-key tests with the copy table in the same commit |
| Visual baselines are brittle across machines | False failures | Pin font rendering, use a 0.5% pixel tolerance, run on one OS for the gate |
| Scope creep into features | Plan never closes | Rule: no new behaviour in this plan; log ideas in the wiki, do not build them |
| A 10 is still an opinion | Goal moves | The eight gates are the contract; the re-audit confirms them |

**Re-audit 2026-12-10.** [The visual audit](visual-audit.md) is re-issued at
**8.5/10**. All 65 findings are closed in code, V-58 only in code. Five new items
stay open: N-02 the `रू` mono face, N-03 the real screen-reader run, N-04 the
five-user test, N-05 the native-speaker copy review, and N-06 the real hardware
paths. N-01 (Kitchen space at 1920px) closed on 2026-12-11: the cards share the row
from 1600px up, and `KitchenViewTest` gates the wide row, even rows and an uncut
long order. Gates 1–7 have recorded evidence. Gate 8 has no evidence.

## Definition of done

- `wiki/visual-audit.md` is re-issued with every finding marked Closed and new
  evidence at four sizes in both languages.
- All eight gates have a recorded pass, with the command or checklist used.
- The working tree contains no unclassed controls and no failing contrast pair.
- A person who has not seen the app can sell one order, find it in Orders and
  Kitchen, mark it ready, see it on the board, complete it, read the report and
  switch language — without a mouse and without help.
- The reviewer's score is 10, or the remaining gap is written as new findings, not
  as an excuse.
