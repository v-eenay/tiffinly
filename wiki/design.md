# Design language

Decided with the business owner on 2026-12-08. This page is the authority for how the UI looks, feels and behaves. It is a set of engineering and design choices, not new product policy; what each screen can do stays in [POS and screens](ui.md) and [domain rules](domain.md).

The style is **Industrial Minimalism** with an **Editorial Hospitality** influence: compact, grid-based and data-first, softened by warm paper tones, confident type and hospitality-grade copy. The visual identity is subtle, confident and operational — it should look like a well-run canteen counter, not a consumer app.

## Tokens

Every colour and size lives in `src/main/resources/ui/app.css`; views never hold colour or font literals.

| Token | Value | Use |
| --- | --- | --- |
| Graphite | `#252823` | Primary ink, rail, primary text, icons |
| Herb Green | `#89966A` | Accent: primary actions, active navigation, ready emphasis |
| Tandoor Orange | `#D9683B` | Secondary accent: destructive and attention actions, demo marking |
| Warm Mist | `#F3F1E9` | Main background |
| Paper | `#FFFEFB` | Surfaces, tables, cards |
| Muted ink | `#6E7268` | Secondary text, captions, hints |
| Line | `#DCD8CA` | Subtle borders and dividers |
| Soft green | `#E9EDE0` | Selected rows, green tints |
| Soft orange | `#F7E3D9` | Destructive tints, demo chip |

Status colours are meaningful and consistent everywhere (Orders, Kitchen, board, tables):

| Status | Text | Background |
| --- | --- | --- |
| Pending | `#8A5A14` | `#F6EBD3` |
| Preparing | `#35566F` | `#E4EBF1` |
| Ready | `#4C5C33` | `#E7EEDC` |
| Completed | `#5B5F55` | `#E8E6DF` |
| Cancelled | `#9C4526` | `#F6E1D7` |

## Typography

- **IBM Plex Sans** for everything: interface, headings, labels, buttons, dense data. Bundled under `src/main/resources/ui/fonts` (SIL Open Font License) so the app does not depend on the machine having it installed.
- **IBM Plex Mono** for prices, totals, tokens, order numbers and other numerals that must line up: the POS total, line totals, table money columns, token feedback, kitchen tokens and board tokens.
- Weights: regular for body, medium for labels, semibold for headings, buttons and emphasis. Avoid more than three weights on one screen.
- Base 13px on a compact scale: 22px view titles, 14–16px section titles, 13px body, 11–12px chips and captions.
- Numerals in tables and money use tabular, monospaced figures; never letter-space digits.

## Spacing and shape

- An 8px spacing system: 4, 8, 16, 24, 32. Gaps and paddings come from those steps, not arbitrary values.
- Corner radius 6–10px: 6px controls and chips, 8px buttons and inputs, 10px surfaces and cards. No pill-shaped chips, no 14–20px card rounding.
- Subtle 1px borders and, only where elevation helps (token overlay), a soft shadow. No gradients, glows, decorative blobs or illustrative chrome.
- Compact but comfortable: 40px table rows, 16px surface padding, 8px grid gaps. Important information stays visible without scrolling on POS, Kitchen and Orders.

## Iconography

- **Lucide** icons, 24px grid rendered at 16–18px with 1.8–2px strokes, round caps and joins, in graphite or the current rail/active colour. Bundled as path data in `ui/icons/Lucide` so the app stays offline.
- One icon vocabulary: cart for POS, clipboard-list for Orders, chef-hat for Kitchen, banknote for Cash, column chart for Reports, crossed utensils for Menu, gear for Settings, monitor for the customer board, printer and volume for print/announce actions.
- Icons always accompany a text label in the rail; icon-only buttons are reserved for compact controls with a tooltip.

## Components

- One button hierarchy: primary (herb green, white text), secondary (paper with border), quiet (text/outline), destructive (soft orange tint with tandoor text). One primary action per screen region.
- Inputs: paper background, 1px line border, 8px radius, 8px padding; focus is a herb-green border rather than a glow.
- Tables: paper surface, subtle header band, 40px rows, left-aligned text, right-aligned mono money, status as a small colour-coded chip with text — never colour alone.
- Empty states are written as helpful sentences with the next step, not blank tables.
- Feedback is immediate and local: saving disables the action and shows progress, success is a short confirmation near the action, errors are plain-language sentences that say what to do next.
- Confirmation dialogs only for destructive or money-affecting actions (cancel order, reset demo data, complete unpaid order). Reversible actions should offer undo instead of a dialog where the feature allows it.

## UX principles

- Design around the real cashier and canteen-receptionist workflow, not the data model: greet, sell, hand over a token, keep the queue moving.
- POS and Kitchen are the priority screens; both must be usable without a mouse and without scrolling for the common case.
- Minimize clicks, typing and navigation. Frequent operations have shortcuts from [POS and screens](ui.md#default-shortcuts); the POS digit keys, `Ctrl+Enter` save and `F1`–`F5` payment modes are the reference.
- Primary actions are obvious and reachable: herb-green save, big ready/preparing actions in Kitchen, status actions next to the order they affect.
- Keep vital information on screen: cart and total on POS, token and items on Kitchen cards, order number and payment on Orders.
- Feedback for every action, including the ones that fail; keyboard focus is visible and tab order follows the visual order.
- Consistency across modules: same tokens, spacing, icon family, status language and error tone everywhere.
- Human, familiar wording. No technical jargon in normal paths; the "Demo data" marking is the only deliberate technical label for staff.
- Prevent mistakes: disable impossible actions, confirm destructive ones, guard against double submission, and show the current state when an action is refused.
- Accessibility: contrast of at least 4.5:1 for text, never colour alone for status, 40px minimum interactive rows in dense areas and visible focus.

## Checklist for every screen

- [ ] Tokens only: no hard-coded colours, fonts, radii or spacing in views.
- [ ] 8px spacing and a 6–10px radius scale.
- [ ] IBM Plex Sans for text, IBM Plex Mono for money and tokens.
- [ ] Lucide icon where an icon is used, aligned with its label.
- [ ] Status shown with both text and colour.
- [ ] Primary action singular and obvious; destructive actions visually distinct.
- [ ] Empty state explains the next step.
- [ ] Errors are plain language with a next action.
- [ ] Keyboard reachable, visible focus, no information hidden behind hover.
- [ ] Checked at 1024x700 and 1366x768.
