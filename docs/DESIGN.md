# NEXUS — Design System & UX Specification (DESIGN.md)

**Status:** Draft v1.0 — all items in [§14 Design Decisions Requiring Approval](#14-design-decisions-requiring-approval) approved by the project owner on 2026-11-29
**Product source of truth:** `PRD.md` (requirement IDs such as `FR-NAV-04` refer to it)
**Owner:** Person 1 (Person 3 reviews map, 3D and visualiser sections) — see `AGENTS.md` §15.
**Scope:** Visual design, interaction and UX rules for every NEXUS screen. Where this document and PRD.md disagree on *behaviour*, PRD.md wins; on *appearance and interaction*, this document wins.

---

## How to use this document

- Rules are written as **MUST / SHOULD / MAY**.
- Use **tokens** (named values such as `color.accent` or `space.4`) everywhere. Never use a raw colour, size or duration that is not a token. If a token is missing, add it here first.
- Use **components** from §6 before creating anything new. A new component needs a written rule here, not one-off styling on a page.
- **[ASSUMPTION]** marks a default chosen without explicit input. **[DECISION]** marks something that needs approval (§14).

---

## 1. Visual Direction

### 1.1 Concept: "Wayfinding, not dashboard"

NEXUS should feel like **good building signage brought to a screen**: airport and hospital wayfinding systems, transit maps, and architectural floor plans. Those systems are calm, legible from a distance, use a small fixed set of symbols, and let one strong colour mean "go this way".

This deliberately rejects the generic AI-SaaS look: no gradient blobs, no purple-to-blue hero gradients, no floating 3D illustrations, no emoji icons, no stat cards with sparkline decoration, no glass on everything, no "glow" used as general decoration.

### 1.2 What carries the identity

| Element | How it is used |
|---|---|
| **The route line** | The single brightest, most saturated thing on screen. Cyan, with a soft glow. Only the route glows. |
| **Floor badges** | Square, signage-style markers ("G", "1", "2") used everywhere a floor is referenced: selectors, instructions, search results, 3D labels. The main recurring brand element. |
| **Plan-drawing aesthetic** | Maps look like architectural plans: thin precise walls, a faint measurement grid, monospaced room codes. |
| **Dark navy base** | A dark, low-glare surface so the map and route stand out, and so it is comfortable on phones inside dim corridors. |
| **Monospace for data** | Room codes, distances, times and algorithm metrics use a monospaced face so numbers line up and look exact. |

### 1.3 Mood words

Precise · Calm · Legible · Confident · Quiet until it matters.

---

## 2. Design Principles

Apply in this order when they conflict.

1. **The route is the product.** On Navigate, every other element is visually quieter than the route and the next instruction. If something competes with the route, reduce it.
2. **Correct before beautiful.** Never let styling hide information: blocked corridors, floor changes and "no accessible route" must be impossible to miss. (PRD NFR-REL-01)
3. **One meaning per colour.** Each semantic colour has one job (§3.3). Cyan means "route / primary action". Red means "blocked / destructive / error". They are never used decoratively.
4. **Never colour alone.** Every state shown by colour also has a shape, pattern, icon or label. (PRD NFR-UX-04)
5. **Text is a first-class output.** Instructions, distances and times are always readable as text, not only as map graphics. (PRD NFR-UX-03)
6. **Map first on small screens.** On phones, the map gets the screen; controls live in sheets that can be dismissed.
7. **Same thing, same look, everywhere.** A floor, a location, a blocked edge, a node type looks identical on Navigate, Explore, Algorithms and Admin.
8. **Calm motion.** Motion explains change (a route being drawn, a floor switching). It never decorates.

---

## 3. Colour

### 3.1 Theme

**[ASSUMPTION]** NEXUS ships **dark theme only** for MVP. A light theme is Post-MVP → [DECISION DD1]. All tokens are defined so a light theme can be added later by swapping values, not renaming tokens.

### 3.2 Base palette (from the Blueprint)

| Token | Value | Use |
|---|---|---|
| `color.bg.base` | `#080D18` | App background, map canvas background |
| `color.bg.raised` | `#101A2B` | Sidebars, panels, top bar, sheets |
| `color.bg.card` | `#142238` | Cards, inputs, list rows, popovers |
| `color.bg.hover` | `#1A2B45` | Hover state of rows and ghost buttons **[added]** |
| `color.bg.selected` | `#0B2A40` | Selected row / active segment background **[added]** |
| `color.border.subtle` | `#1E2E47` | Dividers, card borders **[added]** |
| `color.border.strong` | `#2C4163` | Input borders, focused-container borders **[added]** |
| `color.text.primary` | `#F5F8FF` | Primary text |
| `color.text.secondary` | `#9AADC5` | Secondary text, labels, metadata |
| `color.text.muted` | `#6E819C` | Placeholder, disabled text, axis labels **[added]** |
| `color.text.onAccent` | `#04121F` | Text/icons on cyan or blue filled surfaces **[added]** |
| `color.accent` | `#00C8FF` | Route, primary buttons, focus ring, active selection |
| `color.accent.secondary` | `#397BFF` | Secondary emphasis: source marker, second algorithm in comparisons, links |
| `color.success` | `#2DD4A7` | Success, "open", available elevators, destination marker |
| `color.warning` | `#F5B942` | Warnings, rerouted notice, degraded live connection |
| `color.danger` | `#FF5263` | Blocked edges, errors, destructive actions |
| `color.scrim` | `#080D18` at 70% | Backdrop behind dialogs and modal drawers **[added]** |

Values marked **[added]** are not in the Blueprint; they fill gaps the Blueprint palette leaves (hover, borders, muted text, text on accent).

### 3.3 Semantic rules

| Meaning | Colour | Always paired with |
|---|---|---|
| Active route / primary action / focus | `color.accent` | Line thickness or button shape; focus uses a ring, not colour change alone |
| Route source ("From") | `color.accent.secondary` | Hollow circle marker + "A"/"From" label |
| Route destination ("To") | `color.success` | Pin marker + "B"/"To" label |
| Blocked corridor | `color.danger` | Dashed line + ✕ blocked icon + label/tooltip with reason |
| Unavailable elevator | `color.danger` | Elevator icon with slash + "Unavailable" text |
| Warning / rerouted | `color.warning` | Warning icon + message |
| Success / saved / open | `color.success` | Check icon + message |
| Error | `color.danger` | Error icon + message |
| Accessible connection | no colour change | Wheelchair icon in legend/details only (avoid adding noise to the map) |

Rules:
- `color.accent` MUST NOT be used for decoration, illustrations, borders of ordinary cards, or headings.
- Semantic colours MUST NOT be used as large background fills. Use a tinted surface (the colour at 12% opacity over `color.bg.card`) with a solid-colour icon and border-left or border.
- Only one filled `color.accent` button per view region (§6.1).

### 3.4 Map palette

| Token | Value / rule | Use |
|---|---|---|
| `map.floor.fill` | `#0D1626` | Floor slab / walkable area |
| `map.room.fill` | `#142238` | Room interior |
| `map.room.fill.hover` | `#1A2B45` | Hovered room |
| `map.room.fill.selected` | `color.accent` at 16% | Selected room |
| `map.wall` | `#3A5175` | Walls and room outlines, 1.5 px at default zoom |
| `map.grid` | `#FFFFFF` at 4% | Plan grid (1 m minor lines hidden below a zoom threshold, 5 m major lines) |
| `map.corridor.edge` | `#2C4163` | Navigation edges when shown (Admin, Algorithms) |
| `map.node` | `#6E819C` | Navigation nodes when shown |
| `map.route` | `color.accent` | Route line, 4 px core + glow (§9.4) |
| `map.route.inactive` | `color.accent` at 35% | Route segments on other floors / previous route during reroute |
| `map.route.explored` | `color.accent.secondary` at 45% | Explored nodes (Algorithms page) |
| `map.blocked` | `color.danger` | Blocked edge: 3 px dashed (6 px dash, 4 px gap) |

### 3.5 Contrast requirements

| Pair | Minimum | Notes |
|---|---|---|
| Body text on any background | 4.5 : 1 | `text.primary` and `text.secondary` pass on all three backgrounds |
| `text.muted` | Placeholder/disabled/axis only | MUST NOT be used for information the user needs |
| Large text (≥ 20 px or ≥ 16 px bold) | 3 : 1 | |
| UI boundaries (input borders, focus ring, map route, blocked line) | 3 : 1 against adjacent colour | |
| Text on `color.accent` | MUST use `color.text.onAccent` | White on cyan fails contrast |

Every new colour pair MUST be checked before use.

---

## 4. Typography

### 4.1 Typefaces

| Role | Typeface | Why |
|---|---|---|
| UI and content | **IBM Plex Sans** | Clear, technical, wide language support, distinct from default system/Inter look, free |
| Data, codes, metrics | **IBM Plex Mono** | Aligned digits; room codes and distances read as exact values |

Fallbacks: system UI sans-serif / system monospace. **[DECISION DD2]** — approve the Plex family.

Fonts MUST be self-hosted (or bundled by the framework) and loaded with a swap strategy so text is never invisible while loading. Load only the weights in §4.3.

### 4.2 Type scale

Base size 16 px. Scale ratio ≈ 1.2. Sizes in px; line-height as a multiplier.

| Token | Size | Line height | Weight | Use |
|---|---|---|---|---|
| `type.display` | 40 (mobile 32) | 1.1 | 600 | Landing page title only |
| `type.h1` | 28 (mobile 24) | 1.2 | 600 | Page title |
| `type.h2` | 22 | 1.25 | 600 | Section title, panel title |
| `type.h3` | 18 | 1.3 | 600 | Card title, dialog title |
| `type.body` | 16 | 1.5 | 400 | Default text, instructions |
| `type.body.strong` | 16 | 1.5 | 600 | Current instruction, emphasis |
| `type.small` | 14 | 1.45 | 400 | Secondary text, table cells, helper text |
| `type.caption` | 12 | 1.4 | 500 | Labels on map, legend, timestamps |
| `type.overline` | 12 | 1.3 | 600, uppercase, +0.08em tracking | Panel section labels ("PREFERENCES", "ROUTE") |
| `type.data.lg` | 28 | 1.1 | 500 mono | Hero metrics: distance, time |
| `type.data` | 16 | 1.4 | 400 mono | Room codes, node codes, metrics in tables |
| `type.data.sm` | 13 | 1.3 | 400 mono | Map room codes, edge distances |

### 4.3 Rules

- Weights used: 400, 500, 600 (sans); 400, 500 (mono). No other weights.
- Minimum text size anywhere: **12 px**. Map labels MUST hide rather than shrink below 12 px when zoomed out.
- Line length for paragraphs: 45–75 characters.
- Numbers MUST include units with a thin space: `42 m`, `1 min 05 s`, `0.8 ms`. Units are set in `text.secondary`.
- Sentence case for all headings, buttons and labels. Uppercase only through `type.overline`.
- Never use letter-spacing or weight to fake hierarchy beyond this scale.

---

## 5. Spacing, Layout and Shape

### 5.1 Spacing scale (4 px base)

| Token | Value |
|---|---|
| `space.0` | 0 |
| `space.1` | 4 px |
| `space.2` | 8 px |
| `space.3` | 12 px |
| `space.4` | 16 px |
| `space.5` | 20 px |
| `space.6` | 24 px |
| `space.8` | 32 px |
| `space.10` | 40 px |
| `space.12` | 48 px |
| `space.16` | 64 px |

Component dimensions used by §5.3 and §6 (top bar 56 px, panels 320/360 px, control heights 32/40/48 px, touch target 44 px, badge sizes, sheet peek 120 px) are defined as named tokens alongside the spacing scale in `frontend/src/styles/tokens.css`. **[added]** `size.menu` = 224 px: minimum width of dropdown menus (account menu).

Rules:
- Inside components: `space.2`–`space.4`. Between components in a panel: `space.4`–`space.6`. Between page sections: `space.8`–`space.16`.
- Related items closer together than unrelated items (proximity carries grouping, not extra boxes).
- Do not nest cards inside cards. Use dividers or spacing.

### 5.2 Breakpoints

| Token | Min width | Target |
|---|---|---|
| `bp.sm` | 0 | Phones (design at 360 px and 390 px) |
| `bp.md` | 768 px | Tablets / small laptops |
| `bp.lg` | 1024 px | Laptops |
| `bp.xl` | 1440 px | Large desktops |

### 5.3 Layout types

NEXUS has two layout types. Every page uses one.

**A. App shell (map pages: Navigate, Explore, Algorithms)**
- Full-viewport, no page scroll. The map fills remaining space.
- Top bar: 56 px high.
- Left panel: 360 px (`bp.lg`+), 320 px (`bp.md`).
- Right panel: 360 px (`bp.xl`), overlays as a drawer at `bp.lg`, becomes a bottom sheet below `bp.md`.
- Panels scroll internally; the map never scrolls.

**B. Content page (Landing, Login, Admin, Analytics, 404)**
- Top bar 56 px, then a centred content column.
- Max content width: 1200 px (Admin/Analytics), 960 px (Landing), 400 px (Login form).
- 12-column grid at `bp.lg`+, 24 px gutters; 4 columns with 16 px gutters below `bp.md`.
- Page side padding: `space.4` (mobile), `space.6` (tablet), `space.8` (desktop).

### 5.4 Shape

| Token | Value | Use |
|---|---|---|
| `radius.sm` | 4 px | Floor badges, tags, small chips — square-ish, signage feel |
| `radius.md` | 8 px | Buttons, inputs, list rows, cards |
| `radius.lg` | 12 px | Panels, dialogs, sheets (top corners only for sheets) |
| `radius.full` | 9999 px | Avatars, toggles, map markers |

Rules: no radii above 12 px except `radius.full`. Pills are only for toggles and status chips.

### 5.5 Elevation

The dark UI uses borders and surface colour for depth, not heavy shadows.

| Level | Surface | Border | Shadow | Use |
|---|---|---|---|---|
| 0 | `bg.base` | — | — | Page / map canvas |
| 1 | `bg.raised` | `border.subtle` | — | Panels, top bar |
| 2 | `bg.card` | `border.subtle` | — | Cards, inputs, rows |
| 3 | `bg.card` | `border.strong` | 0 8 24 black @ 40% | Popovers, dropdowns, toasts |
| 4 | `bg.raised` | `border.strong` | 0 16 48 black @ 50% | Dialogs, mobile sheets |

### 5.6 Map overlays (the only place glass is allowed)

Controls that float over the map (zoom buttons, floor selector, 2D/3D toggle, legend, compact route summary on mobile) use a **map overlay surface**: `bg.raised` at 85% opacity with a 12 px background blur and `border.subtle`. If background blur is unsupported or reduced transparency is requested, use solid `bg.raised`.

Glass MUST NOT be used on panels, cards, dialogs or content pages.

### 5.7 Z-order

Map canvas → map labels → map overlays → panels → sheets/drawers → popovers/dropdowns → toasts → dialogs → skip link (when focused).

---

## 6. Reusable Components

Each component lists variants, states and rules. Every interactive component MUST define: default, hover, focus-visible, active/pressed, disabled and (where relevant) loading, selected and error states.

### 6.1 Button

| Variant | Look | Use |
|---|---|---|
| **Primary** | Fill `accent`, text `text.onAccent` | The single main action of a region ("Get route", "Run comparison", "Save") |
| **Secondary** | Fill `bg.card`, border `border.strong`, text `text.primary` | Other actions |
| **Ghost** | No fill/border, text `text.secondary` → `text.primary` on hover with `bg.hover` | Low-emphasis and toolbar actions |
| **Danger** | Fill `danger`, text `text.onAccent` | Confirming a destructive action in a dialog only |
| **Danger ghost** | Text `danger`, no fill | Delete/Block triggers in tables (opens confirmation) |
| **Icon** | Square, ghost or secondary | Zoom, swap, close; MUST have an accessible name and a tooltip |

Sizes: `sm` 32 px high (tables, dense admin), `md` 40 px (default), `lg` 48 px (Landing CTA, mobile primary). Touch targets MUST be ≥ 44 × 44 px on touch devices even if the visual is smaller.

Rules:
- At most one Primary button per panel, dialog or form.
- Loading: label stays, spinner replaces leading icon, button disabled, width does not change.
- Labels are verbs: "Get route", "Block corridor", "Save floor". Never "Submit" or "OK".
- Disabled buttons MUST explain why (helper text or tooltip) when the reason is not obvious.

### 6.2 Floor badge (signature component)

A square marker that shows a floor's short label.

| Property | Rule |
|---|---|
| Size | `sm` 20 px, `md` 28 px, `lg` 36 px |
| Shape | `radius.sm` |
| Content | Short label in `type.data` weight 500: "G", "1", "2", "B1" |
| Default | `bg.card`, border `border.strong`, text `text.primary` |
| Current floor | Fill `text.primary`, text `bg.base` (inverted, like a lit signage panel) |
| On route | Small `accent` dot at top-right corner |
| Has blockage | Small `danger` ✕ at bottom-right (Admin, Explore) |

Used in: floor selector, search results, location cards, instruction steps, route summary, 3D floor labels, admin tables. The full floor name ("Floor 1 — Labs") appears next to the badge where space allows.

### 6.3 Floor selector

- Vertical stack of floor badges (`md`), **highest floor at top**, ordered like a lift panel. Placed as a map overlay on the right edge of the map (desktop) or left edge (mobile, so it doesn't collide with the bottom sheet handle).
- Current floor uses the inverted badge. Floors the route visits show the route dot.
- Keyboard: arrow up/down moves between floors; it behaves as a single radio group.
- With more than 6 floors, the stack scrolls with a fade at the overflow edge. **[ASSUMPTION]** MVP has 3.

### 6.4 Location search field (combobox)

- Input with leading search icon and trailing clear button.
- Opens a results list (elevation 3) below. Each result row: location type icon, name (`type.body`), room code (`type.data.sm`, secondary), floor badge `sm` at the end.
- Groups when empty-query: "Entrances" first, then "Recent" (session only).
- Matches are highlighted by weight 600, not colour.
- Keyboard: ↓/↑ to move, Enter to select, Esc to close; fully accessible combobox pattern.
- States: typing (inline spinner replaces search icon), no results, error — per §8.
- Debounce: 250 ms. **[ASSUMPTION]**

### 6.5 Route endpoints block ("From / To")

- Two stacked search fields connected by a vertical dotted line, with markers on the left: hollow `accent.secondary` circle (From) and `success` pin (To).
- Swap icon button to the right, vertically centred between them.
- "Pick on map" icon button inside each field enters map-pick mode (cursor becomes crosshair, a banner says "Click a place on the map to set your start").

### 6.6 Preference toggles

- Switches with a leading icon and label: Wheelchair accessible, Avoid stairs, Prefer elevator.
- Enabling Wheelchair accessible turns on Avoid stairs and locks it on (disabled with helper text "Included in wheelchair accessible"). (PRD FR-ACC-05)
- Grouped under `type.overline` "PREFERENCES".

### 6.7 Segmented control

- Used for: 2D/3D toggle, algorithm choice (A\* / Dijkstra), Admin tab-like filters.
- Selected segment: `bg.selected` with `accent` text and a 2 px `accent` underline (not only colour fill).
- Behaves as a radio group for keyboard and screen readers.

### 6.8 Route summary

- Top of the right panel (desktop) or collapsed bottom sheet (mobile).
- Three metrics in a row: **Distance** (`type.data.lg` + "m"), **Time** (`type.data.lg` formatted "1 min 05 s"), **Floors** (floor badges of floors visited, joined by a thin arrow).
- Below: algorithm used and preference icons applied, in `type.caption` secondary.
- Rerouted state: a `warning` tinted strip above the metrics ("Route updated — Corridor C closed").

### 6.9 Instruction list (step list)

- Ordered list. Each step: direction icon (straight, left, right, stairs up/down, elevator up/down, arrive), instruction text (`type.body`), segment distance (`type.data.sm`, right-aligned).
- Floor-change steps show the destination floor badge and have a `space.4` divider above and below, so floor segments read as chapters.
- Selected step: `bg.selected` and a 3 px `accent` left bar; clicking a step focuses that segment on the map and switches floor if needed.
- Final step uses the destination pin icon and `type.body.strong`.
- The list MUST be readable by screen readers as a normal ordered list.

### 6.10 Map controls

- Zoom in / zoom out / reset-to-route icon buttons stacked as a map overlay (bottom-right on desktop; right, above the sheet, on mobile).
- 2D/3D segmented control top-right of map.
- Legend button (icon "i") opens a popover listing every map symbol (§6.11).

### 6.11 Map symbols and markers

One icon set for all maps. **[DECISION DD3]** — use **Lucide** (Blueprint) for UI icons; map-specific glyphs (elevator, stairs, wheelchair, entrance, restroom) SHOULD follow ISO 7001 public-information-symbol conventions, drawn in the same stroke weight.

| Symbol | Form |
|---|---|
| Source | 16 px hollow circle, 3 px `accent.secondary` stroke, label "From" on hover/focus |
| Destination | 24 px pin, `success` fill, `bg.base` inner dot |
| Elevator | Square 20 px, `bg.card` with elevator glyph; unavailable = glyph with slash + `danger` border |
| Stairs | Square 20 px with stairs glyph |
| Entrance | Square 20 px with entrance glyph |
| Restroom / facility | Glyph at room centre, `text.secondary` |
| Room label | Room code `type.data.sm` + name `type.caption`, centred; hide name, then code, as zoom decreases |
| Blocked edge | Dashed `danger` line + 18 px circular ✕ badge at the midpoint; reason in tooltip |
| Navigation node (Admin/Algorithms only) | 8 px circle `map.node`; selected = 12 px `accent` ring |

### 6.12 Card

- `bg.card`, `border.subtle`, `radius.md`, padding `space.4`.
- Used for: building cards (Landing), location details, admin summaries.
- A clickable card has a hover (`bg.hover`) and focus ring on the whole card, with a single link target.

### 6.13 Data table (Admin)

- Row height 48 px (`md`), 40 px dense option.
- Header: `type.overline`, `text.secondary`, sticky.
- Cells: `type.small`; IDs and codes in `type.data.sm`.
- Row actions at the end: Edit (ghost), Delete/Block (danger ghost). On mobile, actions collapse into a "more" menu.
- Sorting via header buttons with an arrow icon and `aria-sort`.
- Tables above `bp.md`; below it, rows become stacked cards with label–value pairs.

### 6.14 Form fields

See §7.2.

### 6.15 Dialog

- Elevation 4, `radius.lg`, max width 480 px (confirmations) / 640 px (forms).
- Title `type.h3`, body `type.body`, actions bottom-right: Secondary "Cancel", then Primary or Danger.
- Focus moves into the dialog on open and returns to the trigger on close. Esc closes unless a save is in progress.
- Destructive confirmations MUST name the item and consequences ("Block Corridor C? 2 active routes will be recalculated.").

### 6.16 Sheet / drawer

- Mobile bottom sheet with three snap points: **peek** (handle + summary, ~120 px), **half** (50% viewport), **full** (to 56 px below top). Drag handle 32 × 4 px.
- Side drawer on `bp.lg` for the right panel when there isn't room for both panels.
- Sheet content scrolls only at full snap.

### 6.17 Toast

- Bottom-centre on mobile (above sheet peek), bottom-right on desktop. Max 2 visible; newest on top.
- Variants: success, warning, error, info. Icon + message + optional action ("Undo", "Retry", "View").
- Auto-dismiss after 5 s for success/info; warning and error stay until dismissed. Pausing on hover/focus.
- Announced via a polite live region (errors: assertive).

### 6.18 Banner (inline alert)

- Full-width within its container. Tinted semantic surface, solid icon, message, optional action.
- Used for page-level and map-level conditions (offline, live updates paused, rerouted, no route).

### 6.19 Status chip

- `radius.full`, 24 px high, icon + short label: "Open", "Blocked", "Unavailable", "Live", "Reconnecting".
- Tinted semantic background, solid-colour icon and text.

### 6.20 Skeleton

- Blocks in `bg.hover` with a slow shimmer (1.6 s). Shapes match the real content (rows, text lines, map area).
- Shimmer is removed when reduced motion is requested (static blocks).

### 6.21 Empty state

- Centered within its container: 32 px line icon (`text.muted`), title `type.h3`, one-line explanation `type.small` secondary, optional single action button.
- No illustrations or mascots.

### 6.22 Live connection indicator

- Small status chip in the top bar on Navigate: hidden when connected (no noise); "Reconnecting…" `warning` when the real-time link drops; "Offline" `danger` when the backend is unreachable.

### 6.23 Algorithm result panel

- Header: algorithm name (`type.h3`) + colour key (A\* = `accent`, Dijkstra = `accent.secondary`) shown as a 12 px square **and** a line style (solid vs. long-dash) so the two are distinguishable without colour.
- Metric list: Distance, Explored nodes, Path edges, Avg. execution time (with "over 5 runs" caption). Values in `type.data`.
- When one algorithm is better on a metric, show a small "fewer" / "faster" tag — never colour the losing value red.

---

## 7. Navigation and Forms

### 7.1 Global navigation

**Top bar** (all pages, 56 px, `bg.raised`, bottom border `border.subtle`):
- Left: NEXUS wordmark (text, `type.h3`, weight 600, letter-spaced +0.04em) linking to `/`.
- Centre/left (map pages): building name; a selector if more than one building exists.
- Primary links: Navigate, Explore, Algorithms. Admin and Analytics appear only for Admin users.
- Right: live indicator (map pages), Log in button (guests) or account menu (name, role, Log out).
- Current page link: `text.primary` with 2 px `accent` underline; others `text.secondary`.

**Below `bp.md`:** primary links move into a menu opened from an icon button; the top bar keeps wordmark, page title and the menu button.

**Rules:**
- No left-hand app sidebar for site navigation; the left area on map pages belongs to the task panel.
- Breadcrumbs only in Admin (Building › Floor › …).
- The browser Back button MUST work: Navigate state (building, from, to, floor) is reflected in the URL (PRD §6.2 deep links), Admin tabs are reflected in the URL.
- A "Skip to main content" link is the first focusable element on every page.

### 7.2 Forms

**Field anatomy (top to bottom):** label (`type.small`, weight 500, `text.primary`) → optional hint (`type.caption`, secondary) → input → error or helper text (`type.caption`).

| Rule | Detail |
|---|---|
| Labels | Always visible above the field. Placeholders are examples only ("e.g. Lab 301"), never a replacement for the label. |
| Required/optional | Mark the minority: if most fields are required, mark optional ones "(optional)". |
| Input look | 40 px high, `bg.card`, `border.strong`, `radius.md`, `space.3` horizontal padding. |
| Focus | 2 px `accent` focus ring outside the border, 2 px offset. |
| Error | Border `danger`, error icon + message below in `danger` text, field `aria-invalid` and described by the message. |
| Validation timing | Validate on blur and on submit, not on every keystroke. Re-validate an errored field as the user types so the error clears promptly. |
| Server errors | Field-level server errors are mapped onto the matching fields; general errors appear in a banner at the top of the form. |
| On submit failure | Keep all user input; move focus to the error summary banner, which links to each errored field. |
| Layout | Single column. Two columns only for short paired fields on `bp.lg` (e.g. X and Y coordinates). |
| Units | Show units as a suffix inside the input (`m`), not in the label only. |
| Select vs. radio | ≤ 4 options: radio group or segmented control. More: select or combobox. |
| References | Choosing a node, floor or building uses a searchable combobox showing code + name + floor badge, never a raw ID field. |
| Destructive | Delete is never a form button next to Save; it lives in the table row or at the bottom of an edit page, separated, as Danger ghost. |
| Unsaved changes | Leaving a dirty admin form asks for confirmation. |

**Edge form specifics (Admin):** source and target node comboboxes; distance with "m" suffix and a hint showing the straight-line minimum ("Minimum 12.4 m"); type as segmented control (Corridor, Door, Stairs, Elevator); direction as segmented control (Two-way, One-way →); Accessible switch (forced off and disabled for Stairs with helper text). Validation messages mirror PRD FR-ADM-03 rules in plain language.

---

## 8. Loading, Empty and Error States

PRD §10 defines **what** each state says. This section defines **how** every state looks. Use only the components below.

### 8.1 Pattern by scope

| Scope | Loading | Empty | Error |
|---|---|---|---|
| Whole page | Skeleton of the page layout (never a centred spinner on a blank page) | Empty state component in the content area | Empty-state layout with error icon (`danger`), message, Retry button |
| Map | Map canvas shows plan grid + centred spinner 32 px + "Loading map…" caption | "This floor has no map data yet." empty state over the canvas | Banner over the map + Retry; panels stay usable where possible |
| Panel / list | Skeleton rows (3–5) | Empty state component inside the panel | Inline banner inside the panel + Retry |
| Combobox results | Spinner in field | One non-selectable row "No places match …" | One row with error text + Retry link |
| Button action | Button loading state (§6.1) | — | Toast (error) + keep form state |
| Real-time link | — | — | Live indicator chip (§6.22) + banner if a route may be stale |

### 8.2 Rules

- Show loading UI only if the wait exceeds **300 ms**, then keep it visible for at least **500 ms** to avoid flicker.
- Never replace already-visible content with a skeleton on refresh; show a subtle top-of-container progress bar (2 px `accent`) instead.
- Error messages say what happened and what to do, in plain language; never show codes alone. A reference code MAY appear in `type.caption` for unexpected errors.
- Empty states always offer the next step if the user can take one (admins: "Add a floor"; users: "Clear filter").

### 8.3 Navigation-specific states

| State | Visual treatment |
|---|---|
| No route yet | Right panel empty state: route icon, "Choose a start and destination to get directions." |
| Route calculating | Previous route drops to `map.route.inactive`; Get route button loading; no full-map overlay |
| No route — unreachable | Banner (`danger`) in the route panel; blocked edges on all floors pulse once (§9) and stay marked |
| No route — accessible | Banner (`warning`, not danger: nothing is broken) with secondary button "Show route with stairs" |
| Already at destination | Info banner, no route drawn |
| Rerouted | Warning strip in route summary + toast with "View change" action; old route ghosted for 2 s then removed |
| Rerouted to no route | Danger banner in route summary; old route kept as `map.route.inactive` with the blocked segment marked |
| 3D unavailable | 3D segment disabled with tooltip "3D needs WebGL, which isn't available on this device" |

---

## 9. Interactions and Animations

### 9.1 Motion tokens

| Token | Duration | Easing | Use |
|---|---|---|---|
| `motion.instant` | 100 ms | ease-out | Hover, press, toggle colour changes |
| `motion.fast` | 150 ms | ease-out | Dropdowns, tooltips, popovers |
| `motion.base` | 250 ms | standard (ease-in-out) | Panels, sheets, tab changes, toasts |
| `motion.slow` | 400 ms | standard | Floor switch, camera move to route |
| `motion.route` | 600–1200 ms (scaled by route length, capped) | ease-in-out | Route line draw-on |

Rules:
- Animate only opacity and position/transform. Do not animate layout size in ways that move other content unexpectedly.
- Nothing in the UI loops forever except loading indicators.
- No bounce/elastic easing; no parallax; no scroll-triggered effects.

### 9.2 Reduced motion

When the user's system requests reduced motion, NEXUS MUST:
- Draw routes instantly (no draw-on).
- Replace camera moves and floor transitions with an instant change or a ≤ 150 ms crossfade.
- Disable skeleton shimmer and pulses.
- Keep Algorithm-page exploration available as a step-through instead of autoplay.

### 9.3 Map interactions

| Action | Mouse/trackpad | Touch | Keyboard |
|---|---|---|---|
| Pan | Drag | One-finger drag | Arrow keys (when map focused) |
| Zoom | Scroll / pinch / buttons | Pinch / buttons | `+` / `−` |
| Rotate (3D) | Right-drag or Ctrl/⌘-drag | Two-finger rotate | `Q` / `E` |
| Tilt (3D) | Shift-drag | Two-finger vertical drag | `W` / `S` |
| Select location | Click | Tap | Tab through locations list; Enter |
| Reset view | Reset button | Reset button | `0` |

- Hover on a room shows `map.room.fill.hover` and a cursor change; no tooltip on hover alone for touch-critical info.
- Zoom limits: cannot zoom out past the full floor fitting the viewport ×1.5; cannot zoom in past 1 m ≈ 80 px. **[ASSUMPTION]**
- When a route is shown, the view fits the current floor's route segment with `space.12` padding, at least 16 m of floor across so nearby rooms stay in view, and only within the part of the map not covered by a drawer or the bottom-sheet peek (map controls move clear of them too).

### 9.4 Route rendering

- Route = 4 px `accent` core line, rounded joins and caps, plus a soft outer glow (8 px blur, `accent` at 35%). This is the **only** glow in the product.
- Direction is shown by small chevrons along the line every ~5 m (screen-space spacing ~48 px), so direction is clear without animation.
- Draw-on animation from source to destination using `motion.route` when a new route arrives.
- Segments on floors other than the current one are not drawn in 2D; the floor selector shows route dots instead. In 3D, all segments are drawn, with off-focus floors at `map.route.inactive`.
- At a floor transition node, show a small badge "To 2 ↑" (floor badge + arrow) on the map.

### 9.5 Floor switching

- 2D: current floor crossfades to the next (`motion.slow`), with a slight vertical slide (8 px) in the direction of travel (up/down).
- 3D: camera eases to frame the selected floor; other floors fade to 25% opacity.
- During route step-through, switching steps across a floor change triggers the same transition.

### 9.6 Reroute sequence

1. Toast and warning strip appear (`motion.base`).
2. Blocked edge appears with one 600 ms pulse (scale 1 → 1.3 → 1 on the ✕ badge).
3. Old route fades to `map.route.inactive` (`motion.base`).
4. New route draws on (`motion.route`).
5. After 2 s the old route fades out.

With reduced motion: steps 1, 3 and 4 happen instantly; step 2 has no pulse.

### 9.7 Algorithm animation

- Autoplays once after "Run comparison", both panels synchronised by step count.
- Visited nodes fill to `map.route.explored`; the current node shows a 12 px `accent` ring; the frontier (reached but not yet explored, from N3 `discoveredNodes`) is outlined with a dotted `accent.secondary` ring.
- Final path then draws as a route line in the algorithm's line style.
- Controls: Play/Pause, Restart. Step-through and speed are Post-MVP (PRD US-F3), except under reduced motion where step-through is required.

### 9.8 Feedback rules

- Every user action gets visible feedback within **100 ms** (pressed state, spinner, or result).
- Optimistic updates are not used for blocking/unblocking edges — wait for the server so admins never see a false state.
- Copyable values (room codes, share link) show a "Copied" toast.

---

## 10. Responsive Behaviour

### 10.1 Navigate page

| Breakpoint | Layout |
|---|---|
| `bp.xl` | Left panel (search, preferences) · map · right panel (route summary + instructions), all visible |
| `bp.lg` | Left panel · map; right panel opens as a drawer over the map edge when a route exists, with a toggle |
| `bp.md` | Map full width; left panel collapses into a top card ("From → To" summary) that expands; route details in a bottom sheet |
| `bp.sm` | Map full screen under top bar; From/To card at top (collapses to one line after a route is found); bottom sheet peek shows distance, time, next instruction; half/full show the instruction list |

### 10.2 Explore

- `bp.lg`+: left panel with location list and filter, map right.
- Below `bp.lg`: map full width; location list in a bottom sheet; selecting a location opens its details in the sheet.

### 10.3 Algorithms

- `bp.xl`: graph on the left two-thirds; both result panels stacked on the right.
- `bp.lg`: two graphs side by side (one per algorithm) with result panels beneath each.
- Below `bp.lg`: a single graph with an A\* / Dijkstra segmented control to switch which result is shown; a metrics comparison table always shows both.

### 10.4 Admin

- `bp.lg`+: tabs across the top; table with filters; edit forms open in a right-side drawer (640 px) so the table stays visible.
- Below `bp.lg`: tabs become a select; tables become stacked cards; forms open full screen.
- Graph editing is designed for desktop; on phones, Admin is usable for blocking/unblocking and viewing, and forms remain functional but are not optimised. **[ASSUMPTION]**

### 10.5 General rules

- Design and test at 360, 390, 768, 1024, 1440 and 1920 px widths.
- Touch targets ≥ 44 × 44 px; spacing between adjacent targets ≥ 8 px.
- Respect device safe areas (notches, home indicator) for the top bar and bottom sheet.
- Landscape phone: bottom sheet peek height reduces to 88 px; From/To card collapses by default.
- Never hide a required action behind hover; hover only adds information.

---

## 11. Accessibility Requirements

Target: **WCAG 2.1 AA** (PRD NFR-UX-02), with the stricter rules below.

### 11.1 Perceivable
- Contrast per §3.5.
- Colour is never the only signal (§2 principle 4, §3.3 table).
- Every icon-only button has an accessible name; decorative icons are hidden from assistive technology.
- The map MUST have a text equivalent: on Navigate, the instruction list; on Explore, the location list for the current floor. Both are reachable by keyboard before the map canvas.
- The map canvas has an accessible label describing building and current floor ("Map of Main Block, Floor 1").
- Text resizes to 200% without loss of content; panels scroll rather than clip.

### 11.2 Operable
- Everything is keyboard-operable, including map pan/zoom and floor switching (§9.3).
- Logical focus order: skip link → top bar → left panel → map → right panel.
- Focus ring: 2 px `accent` + 2 px offset, always visible on keyboard focus; never removed.
- No keyboard traps; sheets and dialogs trap focus only while open and release it on close.
- Map keyboard shortcuts work only while the map has focus, and are listed in the legend popover.
- No time limits on user tasks; toasts with actions do not auto-dismiss while focused.

### 11.3 Understandable
- Plain language; instructions use landmarks and floor names, not only directions ("Turn left at the main junction, towards Room 104").
- Error messages identify the field and how to fix it.
- Consistent naming of the same thing across pages (a corridor named "Corridor C" on Admin is "Corridor C" in the reroute message).

### 11.4 Robust
- Use native elements or standard accessible patterns for combobox, switch, radio group, tabs, dialog, toast.
- Live regions: route results and reroutes announced politely ("Route found: 42 metres, about 1 minute, 1 floor change"); errors assertively.
- Language of the page declared (English, PRD A12).

### 11.5 Accessibility-user specifics
- The Wheelchair accessible switch is in the first screen of the Navigate panel on every breakpoint, never hidden in a menu.
- When accessibility preferences are on, the route summary shows the wheelchair/no-stairs icons so the user can confirm the route respects them.
- "No accessible route" never auto-shows an inaccessible route (PRD US-B1).

### 11.6 Testing
- Automated accessibility checks on every page in CI.
- Manual keyboard-only pass and screen-reader pass (VoiceOver on iOS/macOS and NVDA on Windows) for J1, J2 and J3 before MVP sign-off.

---

## 12. Page-Level Layout Guidance

Wireframe notation: boxes show regions, not exact sizes.

### 12.1 Landing (`/`) — Content page

```
┌ Top bar ─────────────────────────────────────────────┐
│ NEXUS     Navigate  Explore  Algorithms     [Log in] │
├──────────────────────────────────────────────────────┤
│  Display title: "Find any room. Every floor."        │
│  One-line description (body, secondary)              │
│  [Start navigating]  [Explore the building]          │
│                                                      │
│  Static plan preview: one floor drawn in map style   │
│  with a sample route line (not an illustration)      │
├──────────────────────────────────────────────────────┤
│  Buildings (h2) — building cards grid                │
├──────────────────────────────────────────────────────┤
│  3 short feature rows: Multi-floor · Accessible ·    │
│  Live rerouting — icon + 1 sentence each             │
├──────────────────────────────────────────────────────┤
│  Footer: Compare algorithms link · project credit    │
└──────────────────────────────────────────────────────┘
```
- The hero visual is a real rendering of the seed building's plan in the map style, so the landing looks like the product. No stock imagery, no abstract gradients.
- If only one building exists, the building section is a single wide card with "Start navigating".
- Title copy is an example; final copy is a content decision.

### 12.2 Navigate (`/navigate`) — App shell

```
┌ Top bar: NEXUS · Building ▾ · links · live chip · account ┐
├ Left panel ──┬────────── Map ──────────────┬ Right panel ─┤
│ ROUTE        │                 [2D|3D] (i) │ Summary      │
│ ○ From  [⇅]  │                             │ 42 m · 1m05s │
│ ● To         │      floor plan + route     │ G → 2        │
│              │                        [2]  │──────────────│
│ PREFERENCES  │                        [1]  │ Steps        │
│ ♿ Wheelchair │                        [G]  │ 1 ↑ ...      │
│ Avoid stairs │                             │ 2 ← ...      │
│ Prefer elev. │                     [+][−]  │ 3 ⧉ To 2     │
│ ALGORITHM    │                       [◎]   │ 4 📍 Arrive  │
│ [A*|Dijkstra]│                             │              │
│ [Get route]  │                             │              │
└──────────────┴─────────────────────────────┴──────────────┘
```
- The Get route button sits at the bottom of the left panel, always visible (sticky) even when the panel scrolls.
- Once a route exists, the left panel stays editable; changing any input marks the current route as out of date ("Inputs changed — Get route to update") instead of auto-recalculating. **[DECISION DD4]**
- Mobile: see §10.1. The bottom sheet peek shows: distance · time · current floor badge · next instruction.

### 12.3 Explore (`/explore`) — App shell

- Left panel: floor heading (badge + name), type filter chips, location list (name, code, type icon).
- Map: no route; locations interactive; selected location highlighted.
- Location details appear as a popover anchored to the room on desktop, in the sheet on mobile: name, code, type, floor, description, **[Navigate here]** primary button.

### 12.4 Algorithms (`/algorithms`) — App shell

- Left panel: From/To (same component as Navigate), preferences, **[Run comparison]**, a 2–3 sentence explanation of each algorithm in collapsible sections.
- Centre: graph view (nodes, edges, blocked edges), shown per floor with the floor selector, or as an abstract graph layout **[DECISION DD5]**.
- Right: two Algorithm result panels (§6.23) and a compact comparison table underneath.

### 12.5 Login / Register (`/login`) — Content page

- Centred 400 px column: wordmark, segmented control (Log in | Register), form, primary button full width.
- No marketing panel or split-screen image.
- After success, return to the previous page.

### 12.6 Admin (`/admin`) — Content page (wide)

```
┌ Top bar ─────────────────────────────────────────────┐
├──────────────────────────────────────────────────────┤
│ h1 Admin   Building: [Main Block ▾]                   │
│ Tabs: Buildings · Floors · Locations · Graph · Closures│
├──────────────────────────────────────────────────────┤
│ Toolbar: search · filters · [+ Add …] (primary)       │
│ Table                                       │ Drawer  │
│                                             │ (form)  │
└──────────────────────────────────────────────────────┘
```
- **Closures** tab is the default tab for admins **[ASSUMPTION]** — it is the most time-sensitive task. It shows a status summary ("2 corridors closed · 1 elevator unavailable") then the list with one-click Unblock.
- **Graph** tab: split view — nodes/edges table on the left, read-only floor map preview on the right highlighting the selected node/edge.
- A building must be selected before Floors/Locations/Graph tabs show data; the selector persists across tabs.

### 12.7 Analytics (`/analytics`) — Post-MVP

- Date range control at top; 4 key numbers in a single row; then ranked lists (Top destinations, Most used corridors) and one line chart (routes over time). Ranked lists are preferred over charts for top-N data. Charts follow §3 semantic colour rules — categorical series do not use `danger`/`success`.

### 12.8 404

- Content page with empty-state component: "This page doesn't exist." + [Go to home].

---

## 13. Content and Voice (UI copy rules)

- Short, direct, friendly. Second person ("your route").
- Name things the way the building does: room codes and official names from data.
- Times: "about 1 min" in the summary is acceptable for times ≥ 60 s; instruction rows show distances, not times.
- Distances: whole metres under 100 m (`42 m`); one decimal not used in the user-facing UI. **[ASSUMPTION]**
- Errors never blame the user ("We couldn't find that place" not "Invalid input").
- No exclamation marks except success confirmations, and sparingly there.

---

## 14. Design Decisions Requiring Approval

| # | Decision | Options | Recommendation | Status |
|---|---|---|---|---|
| **DD1** | Light theme | (a) Dark only for MVP, light later · (b) Both in MVP | **(a)** — Blueprint direction is dark; tokens allow adding light later | ✅ **Approved** — (a) Dark only for MVP |
| **DD2** | Typefaces | (a) IBM Plex Sans + Plex Mono · (b) Inter + JetBrains Mono · (c) System fonts | **(a)** — technical, legible, avoids the generic look | ✅ **Approved** — (a) IBM Plex Sans + Plex Mono |
| **DD3** | Map symbol style | (a) Lucide for UI + ISO 7001-style glyphs for building symbols · (b) Lucide only | **(a)** — people recognise standard public signage symbols | ✅ **Approved** — (a) Lucide + ISO 7001-style glyphs |
| **DD4** | Recalculate when inputs change after a route exists | (a) Mark route out of date; user presses Get route · (b) Auto-recalculate on every change | **(a)** — predictable, avoids flicker and extra requests | ✅ **Approved** — (a) Mark route out of date |
| **DD5** | Algorithms page graph view | (a) Graph drawn on the real floor plan, per floor · (b) Abstract graph layout (React Flow) across all floors | **(a)** for clarity with real geometry; (b) is easier to build — choose based on Person 3's capacity | ✅ **Approved** — (a) Graph on the real floor plan |
| **DD6** | Default floor when Navigate opens | (a) Floor of the source (entrance → Ground) · (b) Last viewed floor | **(a)** | ✅ **Approved** — (a) Floor of the source |
| **DD7** | Brand mark | (a) Text wordmark only for MVP · (b) Commission a logo | **(a)** | ✅ **Approved** — (a) Text wordmark only |

---

## 15. Change Log

| Version | Date | Change |
|---|---|---|
| — | 2026-11-29 | All decisions in §14 approved by the project owner with the recommended options |
| 1.0 | 2026-11-29 | Initial design system derived from PRD.md v1.0 and the NEXUS Blueprint |
| 1.1 | 2026-11-29 | Tokens implemented in `frontend/src/styles/tokens.css` (Tailwind v4 `@theme`). Added `color.scrim` and `size.menu` — approved by the project owner (Person 3), 2026-11-29 |
| 1.2 | 2026-11-30 | §3.4 map tokens `map.room.fill.selected`, `map.route.inactive`, `map.route.explored` and the §9.4–9.6 map animations (`route-draw`, `floor-enter-up/down`, `blocked-pulse`) added to `tokens.css` as specified. Map glyphs (§6.11) are React components in `components/map2d/glyphs.tsx` instead of `public/icons/*.svg` so they inherit token colours — by Person 3; ✅ **approved by Person 1** (tokens.css owner), 2026-12-01 |
| 1.3 | 2026-12-01 | Navigate, Explore and Algorithms pages built (Person 1). Small shared pieces added: `MapStage` (the §8.1 map loading/error/empty-floor states), `MapViewToggle` (2D/3D, §6.10), `LocationTypeIcon` (same glyphs as the legend) and Explore type-filter chips (pill toggles, `aria-pressed`). Deviations for review: Navigate keeps the left panel at `bp.md` instead of collapsing it into a top card (the card is used below `bp.md`); Explore's location details show in a card at the map's top-left instead of a popover anchored to the room; Algorithms uses one map with an "Exploration shown: A\* / Dijkstra" toggle at `bp.lg` instead of two side-by-side graphs. Navigate deep links store From/To as `l<locationId>` or `n<nodeId>` — pending review |
| 1.4 | 2026-12-01 | Admin built (Person 1): `DataTable` (§6.13), `EntityDrawer` forms in the side drawer (§7.2; error summary links to fields, `VERSION_CONFLICT` and discard-changes dialogs), `EntityCombobox` for references (code + name + floor badge), `DeleteDialog` naming the item and its dependents, and the Closures tab (§12.6). `IconButton` gains the §6.1 `dangerGhost` variant for table Delete actions. Graph-tab map preview sits beside the table from `bp.lg` (3 : 2 split) |
| 1.3 | 2026-12-03 | §9.3 route framing: minimum 16 m span and framing inside the uncovered map area; room labels are drawn only when they fit inside the room; Landing preview (§12.1) now uses `FloorPlanMap` in decorative mode with the seed ground floor — by Person 3, **needs Person 1's review** |
| 1.5 | 2026-12-05 | Hardening by Person 1 (T20.2, T20.5, T20.6): accessibility fixes from the new axe end-to-end checks — the map's "To 2 ↑" floor-change badge now has an accessible name that starts with its visible text (WCAG 2.5.3), and `AlgorithmResultPanel` keeps its hint inside the `<dd>` (valid `<dl>`). Both touch Person 3's components — **needs Person 3's review**. States audit: the map spinner appears only after 300 ms (§8.2), Admin save failures also show a toast (PRD §10.6), Navigate marks a missing From/To inline (PRD §10.3), and the Navigate route drawer opens for every outcome, not only found routes |
| 1.4 | 2026-12-06 | §9.7 frontier outline implemented (dotted `accent.secondary` ring, in the legend). §11.6 keyboard-only pass of the map flows (J1 deep link → Get route → map zoom/pan/reset → "To 1 ↑" badge; J2 wheelchair switch → elevator route; 3D Q/E/W/S/±/arrows/0 and floor buttons): all operable, focus visible, order skip link → top bar → panel → map → controls → instructions. Screen-reader runs (NVDA, VoiceOver) still to be done by a person — by Person 3 |
