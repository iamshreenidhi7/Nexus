# DESIGN.md — NEXUS Visual Design & UX System

| Field | Value |
|---|---|
| Product | NEXUS — Indoor Navigation & Path Optimization |
| Document | Design source of truth (visual design, UX patterns, components) |
| Version | 1.0 (Draft for approval) |
| Depends on | `PRD.md` v1.0 (product source of truth) |
| Last updated | 2026-11-29 |

### How to use this document

- `PRD.md` decides **what** the product does. This document decides **how it looks and behaves**. If they conflict on behaviour, PRD wins; on presentation, this document wins.
- All values are **tokens** (named, reusable). Components and pages MUST use tokens, never raw values. A new value needs a new token added here first.
- **MUST / SHOULD / MAY** follow RFC 2119.
- **[DD-n]** = design decision requiring owner approval; the recommended option applies until changed.
- Screen IDs (`P-01`…), requirement IDs (`FR-`, `NFR-`, `US-`) refer to `PRD.md`.

---

## 1. Visual Direction

### 1.1 Concept: "Wayfinding instrument"

NEXUS should feel like a **precise instrument used in a real building**, like airport signs or a transit map, not a marketing dashboard. The map is the product. Everything else is quiet controls around it.

Reference qualities (not a moodboard to copy):

- **Transit diagrams:** one strong route colour, clear line hierarchy, legible labels, nothing decorative.
- **Building signage:** large and unambiguous floor numbers, standard pictograms for stairs, elevator, accessible route and restroom.
- **Engineering tools:** monospaced figures for measurements, exact numbers, visible system state.

### 1.2 Departures from the Blueprint direction

The Blueprint proposes "futuristic, premium… glassmorphism panels, subtle grid details, glowing route lines". This document keeps its **dark navy + cyan identity** but removes the decoration that hurts usability:

| Blueprint | This system | Reason |
|---|---|---|
| Glassmorphism (blurred translucent panels) | **Solid surfaces** with 1 px borders | Blur over a busy map lowers text contrast and costs GPU on low-end phones |
| Glowing route lines | **Solid route line with a dark casing** (outline); no glow | Glow blurs line edges and hides adjacent corridors; a casing gives contrast against any background |
| Subtle background grid | Grid only **inside the map**, as an optional scale reference | Decorative grids elsewhere are noise |
| "Smooth camera transitions" everywhere | Motion only to **explain change** (§9) | Motion as decoration slows users and triggers vestibular issues |

**[DD-1]** Approve these departures. Recommended: **approve**.

### 1.3 Things this product must NOT look like

- Gradient hero banners, gradient text, neon glows, floating 3D blobs, or abstract illustrations.
- Rows of identical cards showing big KPI numbers with tiny sparklines.
- Emoji used as icons; illustrated mascots in empty states.
- Pill-shaped everything, oversized rounded corners, soft drop shadows on every element.
- Purple-to-blue gradients, "AI sparkle" iconography.

---

## 2. Design Principles

Apply these in order when they conflict.

1. **The route is the hero.** At any moment the user should see, in priority order: where they are going, the next step, and the route line. Everything else is secondary in size, colour and position.
2. **Never mislead.** The interface must not show a route that is invalid. Stale, blocked or unavailable states are always visible and explained in words (PRD §12 rule 4).
3. **One accent, one meaning.** Cyan means "your route / primary action". It is never used for decoration. Each status colour has one meaning (§3.4).
4. **Text is the real interface; the map is the illustration.** Every piece of route information on the map also exists as text (step list, summary). The map is never the only channel (NFR-09).
5. **Calm by default, loud on change.** Steady state is low-contrast and still. A closure, reroute or error gets clear colour, position and an announcement.
6. **Exact numbers, plain words.** Show measurements precisely (`42 m`, `1 min 5 s`) and write instructions as a person would say them ("Take Elevator A to Floor 3").
7. **Same thing, same look, everywhere.** A closure looks identical in Navigate, Algorithm Lab and Admin.

---

## 3. Color

### 3.1 Theme

**[DD-2]** MVP ships **one dark theme**, following the Blueprint. All colours are defined as **semantic tokens** so a light theme (useful for phones in bright corridors or kiosks) can be added later without touching components. Recommended: **dark only for MVP; light theme post-MVP**.

Contrast values below are measured against `color.bg.canvas` unless noted. All text pairs meet WCAG 2.1 AA (≥ 4.5:1). All meaningful non-text pairs meet ≥ 3:1.

### 3.2 Neutral / surface tokens

| Token | Hex | Use | Contrast note |
|---|---|---|---|
| `color.bg.canvas` | `#0B1220` | App background | — |
| `color.bg.map` | `#0E1626` | Map viewport background | — |
| `color.bg.surface` | `#121B2C` | Panels, sidebars, sheets | — |
| `color.bg.raised` | `#1A2538` | Popovers, menus, dialogs, hovered rows | — |
| `color.bg.inset` | `#0B1220` | Inputs, code blocks, sunken areas | — |
| `color.border.subtle` | `#2A3750` | Dividers, panel edges (decorative only) | 1.6:1 — never the only boundary of a control |
| `color.border.control` | `#5F708E` | Input, checkbox and toggle outlines | ≥ 3.0:1 on all surfaces |
| `color.text.primary` | `#EEF2F8` | Body text, headings | 16.7:1 |
| `color.text.secondary` | `#A3B1C6` | Supporting text, labels | 8.6:1 |
| `color.text.tertiary` | `#8A97AD` | Hints, timestamps, placeholders | ≥ 5.2:1 on all surfaces |
| `color.text.disabled` | `#6B7A94` | Disabled labels (exempt from contrast, but kept ≥ 3:1) | 4.3:1 |
| `color.text.onAccent` | `#0B1220` | Text on cyan or status fills | 9.2:1 on accent |

### 3.3 Accent

| Token | Hex | Use |
|---|---|---|
| `color.accent` | `#2EC5F0` | Active route line, primary button fill, selected state, focus ring |
| `color.accent.hover` | `#5AD3F4` | Hover of accent fills |
| `color.accent.subtle` | `#2EC5F0` at 14% opacity over the surface | Selected row and selected chip backgrounds |

Cyan is reserved for **the user's route and the single primary action** on a screen. Links use `color.text.primary` with an underline, not cyan.

### 3.4 Status (each colour has exactly one meaning)

| Token | Hex | Meaning | Always paired with |
|---|---|---|---|
| `color.status.danger` | `#FF6B78` | **Blocked / closed / error** | ✕ icon or hatch pattern + text |
| `color.status.warning` | `#F5B942` | **Caution / stale / degraded** (route may be outdated, live updates paused, validation warnings) | ⚠ icon + text |
| `color.status.success` | `#2DD4A7` | **Confirmed / restored / valid** (closure ended, import succeeded) | ✓ icon + text |
| `color.status.info` | `#5B8CFF` | **Neutral system info** (reroute in progress, informational banners) | ⓘ icon + text |

Status colours appear as: text and icons on dark surfaces, a 4 px left bar on banners, and a 12% tint fill. They MUST NOT be used as large solid fills except for destructive buttons (danger).

### 3.5 Map palette

The map uses its own tokens so its legibility can be tuned independently.

| Token | Hex / style | Element |
|---|---|---|
| `map.corridor` | `#53647F`, 3 px | Walkable edges (context) — 3.0:1 on map bg |
| `map.corridor.otherFloor` | `#53647F` at 35% | Edges of the floor below, as a ghost (optional, off by default) |
| `map.room.fill` | `#16213A` | Room polygons / floor-plan tint |
| `map.room.label` | `color.text.secondary` | Room labels |
| `map.node` | `#6B7A94`, 4 px dot | Junction nodes (visible only at high zoom or in Admin/Lab) |
| `map.route` | `color.accent`, 6 px, **casing** 2 px `#0B1220` each side | Active route on current floor |
| `map.route.offFloor` | `color.accent` 6 px dashed (8/6) | Route segments that continue on another floor (connector stubs only) |
| `map.route.travelled` | `color.accent` at 40% | Steps already completed |
| `map.route.stale` | `#8A97AD` dashed (4/4) | Previous route after a reroute, shown for 3 s, then removed |
| `map.blocked` | `color.status.danger` 4 px + 45° hatch on area + ✕ marker | Closed edge, node or elevator |
| `map.start` | `color.text.primary` ring with dark centre | Start marker |
| `map.destination` | `color.accent` filled pin with dark outline | Destination marker |
| `map.current` | `color.text.primary` filled circle + accent ring | Current step position |
| `map.connector` | Icon badge on `color.bg.raised` with `color.border.control` | Stairs / elevator / ramp locations |
| `map.inaccessible` | `color.status.warning` small ⚠ badge | Inaccessible door/edge (Admin and when wheelchair mode is on) |

### 3.6 Algorithm Lab series

Two colours that stay distinguishable with common colour-vision deficiencies. Always paired with a **letter mark** (D / A) and a shape.

| Token | Hex | Series | Shape |
|---|---|---|---|
| `lab.dijkstra` | `#FF9F43` (orange) | Dijkstra | Filled circle |
| `lab.astar` | `#B18CFF` (violet) | A* | Filled diamond |
| `lab.both` | `#EEF2F8` outline | Explored by both | Ring |
| `lab.frontier` | Series colour at 40% | In priority queue, not yet settled | Hollow shape |

The **final route** in the Lab uses `map.route` (cyan), the same as in Navigate.

---

## 4. Typography

### 4.1 Typefaces

| Role | Family | Fallback | Why |
|---|---|---|---|
| UI and content | **Atkinson Hyperlegible Next** | system-ui, sans-serif | Designed for low-vision readers; clearly distinguishes characters that are easy to confuse (I/l/1, O/0), which matters for room codes; fits an accessibility-first product and avoids the default-SaaS look |
| Numbers, codes, IDs | **Atkinson Hyperlegible Mono** | ui-monospace, monospace | Same family; fixed-width figures keep metrics aligned in tables and counters |

**[DD-3]** Approve the type pairing. If the fonts can't be self-hosted, use **IBM Plex Sans / IBM Plex Mono**. Recommended: **approve Atkinson Hyperlegible**.

Rules:
- Self-host fonts; preload only the regular and semibold weights; use `font-display: swap`.
- Weights: **400 Regular**, **600 Semibold** only. No light or thin weights on a dark background. Bold (700) only for floor numbers in the floor selector.
- Use **tabular figures** for every number that updates or appears in a column.
- Room codes, node IDs, edge IDs and metrics always use the mono face.

### 4.2 Type scale

Base 16 px. Line heights are on a 4 px grid.

| Token | Size / line height | Weight | Use |
|---|---|---|---|
| `type.display` | 32 / 40 | 600 | Landing page title only |
| `type.h1` | 24 / 32 | 600 | Page title |
| `type.h2` | 20 / 28 | 600 | Panel and section titles |
| `type.h3` | 16 / 24 | 600 | Sub-sections, card titles |
| `type.body` | 16 / 24 | 400 | Default text; **current step instruction** |
| `type.bodySm` | 14 / 20 | 400 | Secondary text, table cells, form help |
| `type.caption` | 12 / 16 | 400 | Timestamps, map legend, meta (never for essential information) |
| `type.label` | 14 / 20 | 600 | Form labels, button text, tab labels |
| `type.metric` | 24 / 32 | 600 mono | Route summary numbers (time, distance) |
| `type.metricSm` | 14 / 20 | 400 mono | Table metrics, IDs |
| `type.floor` | 18 / 24 | 700 | Floor selector numbers |
| `type.mapLabel` | 12–14 px (zoom-scaled), 600, 2 px dark halo | — | Room labels on map |

Rules:
- Minimum text size is **14 px** for anything a visitor must read; 12 px is only for captions and the legend.
- Maximum line length for prose is **72 characters**.
- Sentence case everywhere ("Get route", not "Get Route"). No all-caps except the floor badge abbreviation (e.g., "G").

---

## 5. Spacing, Layout and Shape

### 5.1 Spacing scale (base 4 px)

| Token | Value | Typical use |
|---|---|---|
| `space.0` | 0 | — |
| `space.1` | 4 px | Icon-to-text gap, tight stacks |
| `space.2` | 8 px | Inside compact controls, between related items |
| `space.3` | 12 px | Input padding, list item padding |
| `space.4` | 16 px | Default gap; panel padding on mobile |
| `space.5` | 24 px | Panel padding on desktop; between groups |
| `space.6` | 32 px | Between sections |
| `space.7` | 48 px | Page-level vertical rhythm |
| `space.8` | 64 px | Landing page only |

Rule: **inside a group < between groups < between sections**. Never use two adjacent spacing values to separate the same level of content.

### 5.2 Shape

| Token | Value | Use |
|---|---|---|
| `radius.sm` | 4 px | Badges, chips, table row highlights |
| `radius.md` | 6 px | Buttons, inputs, menus |
| `radius.lg` | 10 px | Panels, dialogs, bottom sheet top corners |
| `radius.full` | 9999 px | Only circular icon buttons and status dots |

### 5.3 Elevation

Depth comes from **surface colour + border**, not shadows.

| Level | Surface | Border | Shadow | Use |
|---|---|---|---|---|
| 0 | `bg.canvas` / `bg.map` | — | none | Page, map |
| 1 | `bg.surface` | `border.subtle` | none | Panels, sidebars, sheets |
| 2 | `bg.raised` | `border.subtle` | `0 4px 16px rgba(0,0,0,.35)` | Menus, popovers, comboboxes, toasts |
| 3 | `bg.raised` | `border.subtle` | `0 8px 32px rgba(0,0,0,.5)` + scrim `rgba(4,8,16,.6)` | Dialogs |

Panels that float over the map (map controls, mobile sheet) use Level 1 with a shadow from Level 2 so they separate from map content.

### 5.4 Z-index layers

`map (0) < map overlays/markers (10) < floating map controls (20) < panels/sheet (30) < banners (40) < popovers/menus (50) < toasts (60) < dialogs (70)`

### 5.5 Breakpoints and grid

| Token | Min width | Layout |
|---|---|---|
| `bp.sm` | 0 | Phone: single column, map + bottom sheet |
| `bp.md` | 768 px | Tablet: map + one side panel |
| `bp.lg` | 1200 px | Desktop/kiosk: two side panels around the map |
| `bp.xl` | 1600 px | Wide: panels keep max width; the map takes the extra space |

- Content pages (Admin, Landing) use a 12-column grid, 24 px gutters (16 px on `sm`), max content width **1200 px**.
- Side panels have fixed widths: left **360 px**, right **380 px** (`lg`); a single panel is **360 px** (`md`).
- The map always fills the remaining space and is never narrower than 50% of the viewport on `md` and above.

### 5.6 Icons

- One icon set: **Lucide** (in the Blueprint stack), 1.75 px stroke, sizes **16 / 20 / 24 px**.
- Wayfinding pictograms (stairs, elevator, accessible, restroom, entrance, ramp) follow **ISO 7001 / standard signage** shapes. Use a custom set if Lucide lacks a close match; never improvise metaphors.
- Icons always have a text label, except universally understood icon buttons (close, zoom ±), which then require an accessible name and a tooltip.

---

## 6. Components

Every component lists its **states**: default, hover, focus-visible, active/pressed, selected, disabled, loading, error (as applicable). Hover never carries information that isn't also available on focus or tap.

### 6.1 Global state rules

| State | Treatment |
|---|---|
| Hover | Background shifts one surface level up, or the accent fill gets lighter (`accent.hover`). No movement or scaling. |
| Focus-visible | 2 px `color.accent` ring with a 2 px `bg.canvas` gap (offset). Always visible on keyboard focus. Never removed. |
| Pressed | Background one level down; 80 ms. |
| Selected | `accent.subtle` background + 2 px accent left bar (lists) or accent border (chips/segments). |
| Disabled | `text.disabled`, no hover, `cursor: not-allowed`; the reason is shown in a tooltip or helper text when it isn't obvious. |
| Loading | Content swapped for a spinner or skeleton; the control keeps its size (no layout shift). |
| Error | `status.danger` 1 px border + icon + message below the control. |

### 6.2 Buttons

| Variant | Look | Use | Limit |
|---|---|---|---|
| Primary | `accent` fill, `text.onAccent` | The one main action of a view ("Get route", "Save closure", "Import") | **Max one per view/panel** |
| Secondary | Transparent, 1 px `border.control`, `text.primary` | Other actions | — |
| Ghost | Text only, hover background | Low-emphasis actions in toolbars and lists | — |
| Destructive | `status.danger` fill, `text.onAccent` | "End closure", "Delete" — only inside confirmation dialogs | — |
| Icon button | 40 × 40 px (44 × 44 touch), ghost style | Map controls, close, row actions | Accessible name required |

Sizes: **md 40 px tall** (default), **lg 48 px** (primary action on mobile and kiosk). Label in `type.label`; 16 px horizontal padding; icon optional before the label. Loading: the label stays and a spinner replaces the icon; the button is disabled.

### 6.3 Location search (combobox)

Used for Start, Destination, closure targets and admin entity lookup.

- Input with a leading icon (start = ring icon, destination = pin icon), clear button, and an optional "Choose on map" icon button.
- Results list (Level 2): each row shows **name** (body), **code** (mono) · **type** · **floor badge**. The matched substring is bold. Max 20 rows; keyboard ↑/↓/Enter/Esc.
- With empty focus: show **common start points** (PRD `is_common_start`) for Start, and **recent selections in this session** for Destination (in memory only, no persistence).
- States: idle, typing (debounce 300 ms), loading (inline spinner, previous results kept), results, no results (§8.2), error (inline "Search unavailable. Retry").
- Implements the WAI-ARIA combobox pattern.

### 6.4 Preference toggles

The "Route options" group in Navigate and the Lab.

- Three **switches** with labels and icons: *Wheelchair accessible*, *Avoid stairs*, *Prefer elevators*.
- When *Wheelchair accessible* is on, *Avoid stairs* shows as on, is locked, and has the helper text "Included in wheelchair mode" (FR-34).
- Each option has one line of helper text on first view ("Never uses stairs or inaccessible doors").
- Changing an option with an active route **recalculates automatically** and announces "Route updated for wheelchair access".

### 6.5 Floor selector

A signature component modelled on an **elevator button panel**: a vertical stack ordered top floor first.

- Each floor is a 44 × 44 px square button with the floor label (`type.floor`: "3", "2", "G", "B1").
- Current floor: accent border + `accent.subtle` fill.
- Floors on the route: small cyan dot on the right edge. Start floor: ring marker; destination floor: pin marker.
- Floor with an active closure on the route: small danger dot (with accessible text).
- More than 7 floors: scrollable with up/down chevrons; the current floor is kept in view.
- Position: floating on the map, top-right (`md`+) or right edge above the sheet (`sm`).
- Keyboard: arrow keys move between floors; PageUp/PageDown also work while the map has focus.

### 6.6 Route summary

Top of the route panel.

- Row of three metrics in `type.metric` with captions: **Time** (`2 min 10 s`, rounded to 5 s), **Distance** (`142 m`), **Floors** (`1 → 3`).
- Under them: chips for the active preferences (e.g., "♿ Wheelchair") and the algorithm only if it isn't the default ("Dijkstra").
- Time format: under 60 s → `45 s`; under 60 min → `2 min 10 s`; always round to 5 s (show ~ before it in screen-reader text).
- Distance: whole metres; ≥ 1000 m → `1.2 km`.

### 6.7 Step list (turn-by-turn)

The primary text representation of the route.

- Ordered list. Each step: direction **icon** (24 px: straight, slight left/right, left, right, U-turn, stairs up/down, elevator, arrive) + **instruction** (`type.body`) + meta line (`type.bodySm`, secondary: distance for the step, floor badge).
- **Current step**: selected style, instruction in `type.h3`, auto-scrolled into view.
- Completed steps: `text.tertiary`, check icon.
- Floor transition steps get a full-width divider labelled "Floor 1 → Floor 3".
- Controls: **Previous / Next step** buttons (lg on mobile), fixed at the bottom of the panel. Tapping a step makes it the current step and moves the map there.
- A step affected by a closure gets a danger left bar and "Closed" badge until the reroute replaces it.

### 6.8 Banners (persistent, in context)

Used for state that remains true until resolved: closure reroute, stale route, live updates paused, no route.

- Full width of its container (route panel or top of page); 4 px status-coloured left bar; icon; title (`type.label`) + one sentence; optional action (secondary/ghost button); optional dismiss.
- Max **one banner per container**; the highest severity wins (danger > warning > info > success).
- Announced via `aria-live="polite"` (`assertive` only for "Your route was blocked").

### 6.9 Toasts (transient confirmation)

- Bottom-left (`md`+), top (`sm`, above the sheet). Level 2. Auto-dismiss after 5 s; pause on hover/focus; max 3 stacked.
- Only for **confirmations of the user's own actions** ("Closure saved", "Import complete"). Never for errors that need action — use inline errors or banners.

### 6.10 Badges and chips

- **Floor badge**: mono, `radius.sm`, `bg.raised`, e.g., `F3`.
- **Status badge**: icon + word, status colour text on a 12% tint: `Active`, `Scheduled`, `Ended`, `Closed`, `Inaccessible`.
- **Chip** (selectable filter/preference): secondary style; selected = accent border + subtle fill.

### 6.11 Panels and bottom sheet

- **Side panel**: Level 1, fixed width (§5.5), header (title + optional actions), scrollable body, optional sticky footer (primary action / step controls).
- **Bottom sheet** (`sm` only): three snap points — **peek** (96 px: next step or search field), **half** (50% height: summary + steps), **full** (minus 64 px top). Drag handle (accessible as a button that cycles the snap points). The map stays interactive above the sheet in peek/half.

### 6.12 Tabs and segmented control

- **Tabs** (Admin Map Data: Nodes / Edges / Locations / Elevators): underline style, 2 px accent indicator, `type.label`.
- **Segmented control** (2D / 3D, Lab view: Side by side / Overlay): two to four options, bordered group, selected = accent subtle fill + border.

### 6.13 Tables (Admin, Lab metrics)

- Row height 44 px; `type.bodySm`; IDs and numbers in mono, **right-aligned**.
- Header sticky, `text.secondary`, sortable columns show a direction icon.
- Row hover = `bg.raised`; selected row = selected style; the selected row highlights the entity on the 2D preview (and the reverse).
- Row actions: one ghost icon button opening a menu (Edit, Close/Block, Delete). Max 2 visible actions per row.
- Built-in states: loading (5 skeleton rows), empty (§8.2), error (inline error row with Retry).
- On `sm`, tables become stacked definition lists (Admin on mobile is read-mostly).

### 6.14 Dialogs

- Level 3, max width 480 px (form dialogs 640 px), `radius.lg`, focus trapped, Esc closes (unless a save is in progress), focus returns to the trigger.
- Title states the action ("End closure on Elevator A?"); body states the consequence ("Routes will use Elevator A again immediately."); buttons: Cancel (secondary, left) + action (right).
- Destructive confirmations require a dialog; non-destructive actions never do.

### 6.15 Map components

| Component | Rules |
|---|---|
| **Map canvas** | Pan (drag / arrow keys), zoom (wheel, pinch, + / − keys), double-tap to zoom. Bounded to the building extent + 20%. Default view: fit the whole floor; with a route, fit the route segment on the current floor. |
| **Map controls** | Vertical group bottom-right: Zoom in, Zoom out, Fit route (or Fit floor), 2D/3D toggle (if enabled). Icon buttons with tooltips. |
| **Legend** | Collapsible, bottom-left, closed by default after first visit. Shows only symbols present on the current floor. |
| **Labels** | Room labels shown by zoom level: large rooms first; collisions are hidden, never overlapped. Destination and start labels always show. |
| **Markers** | Start, destination, current step, connectors (stairs/elevator/ramp), closures. Min hit area 44 × 44 px; selecting a marker shows a popover (name, code, floor, actions "Set as start/destination"). |
| **Closure marker** | ✕ in a danger circle at the edge midpoint or on the node; blocked edge is drawn in `map.blocked` with hatching on the area. Popover: target name, reason, "until 17:00" or "until further notice". |
| **Route direction** | Chevrons every 40 px of screen length along the route line show direction. One-way corridors show a small arrow in `map.corridor` colour. |
| **Off-floor connector** | At a stairs/elevator node on the route: badge "To Floor 3 ↑" that switches floor on tap. |

### 6.16 Form controls

| Control | Rules |
|---|---|
| Text input | 40 px tall (48 px on mobile), `bg.inset`, 1 px `border.control`, `radius.md`, 12 px padding. Label above (never placeholder-only). |
| Number input with unit | Unit suffix inside the field (`m`, `s`), mono value, right-aligned. |
| Select | Native select on mobile; custom listbox (Level 2) on desktop when search is needed. |
| Checkbox / switch | 20 px box / 36 × 20 px switch, `border.control`; label clickable; switch for immediate effects (preferences), checkbox for values submitted with a form. |
| Date-time | Date + time fields with the building's local time zone shown as text ("IST"). Quick picks for closure end: "In 1 hour", "End of day", "No end time". |
| Textarea | Closure reason: 2 rows, grows to 5, 200 character counter. |
| File drop | Import: dashed `border.control` drop zone + "Choose file" button; shows file name, size, and replace/remove. |

---

## 7. Navigation and Forms

### 7.1 Application navigation

**Public area** (Visitor): minimal top bar, 56 px tall.

- Left: NEXUS wordmark (plain text in `type.h3`, links to `/`) · building name (opens building switcher if > 1 building).
- Right: **Navigate** · **Algorithm Lab** (text links; current page has a 2 px accent underline). "Staff sign in" as a ghost link at the far right.
- On `sm`: wordmark + building name; Lab and Staff sign in move to a menu icon button.

**Admin area**: left sidebar (240 px; collapses to a 64 px icon rail on `md`; becomes a top menu on `sm`).

- Items: Buildings · Map data · Closures · Activity (SHOULD) · Analytics (COULD, hidden until built).
- Sidebar footer: signed-in username, "View public map", "Sign out".
- Page header: breadcrumb (`Buildings / Demo Block / Map data`), page title (`type.h1`), primary action on the right.

Rules:
- Never hide **Navigate** behind more than one tap.
- The current location in navigation is always shown (underline/selected item + page title).
- Deep links: the Navigate URL holds building, start, destination and preferences so a route can be shared or bookmarked (no personal data in the URL).

### 7.2 Form rules

1. **Labels above fields**, always visible. Optional fields are marked "(optional)"; required fields aren't marked with asterisks.
2. **Single column** forms, max 560 px wide; related short fields (x / y, start / end time) may sit side by side on `md`+.
3. **Validate on blur and on submit**, not on every keystroke. When the user fixes an error, clear it as they type.
4. Error message below the field: danger icon + specific text saying how to fix it ("Length must be greater than 0 m"), linked via `aria-describedby`.
5. On submit with errors: an error summary at the top listing each error as a link to its field; focus moves to the summary.
6. Primary action at the bottom-left of the form (aligned with fields), Cancel next to it. Sticky footer on long forms.
7. Saving: button shows loading; the form stays visible; on success, toast + return to the list (or stay, for repeated edits).
8. **Unsaved changes**: navigating away shows a confirm dialog.
9. Never clear user input after a server error.
10. Picking entities: closure targets and node references can be chosen with **search** or **by clicking on the 2D preview** — both always available.

### 7.3 Writing style (UI copy)

- Voice: calm, direct, specific. Second person ("your route"). No exclamation marks, no jokes in error states.
- Instructions: verb first, landmark when available, distance last: "Turn left at the Library entrance, then continue 20 m".
- Errors: what happened + why (if known) + what to do: "No wheelchair-accessible route right now. Elevator A is closed for maintenance until 17:00. Ask at reception for help."
- Use the building's own names (room codes, "Elevator A"); never show internal IDs to visitors (IDs are for Admin and the Lab).
- Use "closure" in the UI (not "obstacle" or "edge block"), matching the PRD.

---

## 8. Loading, Empty and Error States

PRD §10 defines **when** each state happens; this section defines **how it looks**.

### 8.1 Loading

| Pattern | When | Look |
|---|---|---|
| **Skeleton** | First load of structured content (building list, tables, route panel) | `bg.raised` blocks matching the final layout; no moving shimmer, only a gentle 1.2 s opacity pulse, turned off with reduced motion (§9.4) |
| **Inline spinner** | Short actions in a control (search, button) | 16 px spinner, accent; control keeps its size |
| **Map loading** | Map data not ready | Map area shows `bg.map` + centred spinner + "Loading floor plan…"; floor selector disabled |
| **Long wait** | Any load > 10 s | Add text "Still loading…" + Retry button |
| **Recalculating** | Reroute or preference change | Current route dims to 40%; info banner "Updating your route…"; step controls disabled |

Rules: show nothing for the first **300 ms** (avoid flashes); once shown, keep a loading indicator visible for at least **500 ms**. Never block the whole screen with a full-page spinner after first load.

### 8.2 Empty

Structure: optional 24 px icon (Lucide, `text.tertiary`) · title (`type.h3`) · one sentence (`type.bodySm`, secondary) · at most one action. Left-aligned inside panels; centred only in the map area and full-page states. **No illustrations.**

| Context | Title / sentence / action |
|---|---|
| No route yet (Navigate) | "Where to?" / "Choose where you are and where you want to go." / list of common start points below |
| Search no results | "No places match 'xyz'" / "Try a room number, like 301, or a different word." |
| Floor not on route | Small map overlay chip: "Your route doesn't use this floor. Go to Floor 3" (button) |
| No closures (Admin) | "No active closures" / "All routes are open." / "New closure" |
| No buildings (Admin) | "No buildings yet" / "Import a building file to get started." / "Import building" |
| No buildings (Visitor) | "No buildings available" / "Check back later." |
| Building without map data | "This building has no map yet" / (Admin: "Import map data") |

### 8.3 Errors

| Level | Pattern | Example |
|---|---|---|
| **Field** | Inline below the control (§7.2) | "Choose a destination" |
| **Panel / result** | Error block replacing the result, with danger left bar, explanation and actions | No route: shows the reason, the closures involved (each clickable to show it on the map), and relevant actions ("Turn off Prefer elevators" only if it applies — never suggest turning off wheelchair mode) |
| **Persistent condition** | Banner (§6.8) | "Live updates paused — reconnecting…" (warning) |
| **Page** | Full-area message with Retry | "Can't reach NEXUS. Check your connection, then try again." |
| **Admin validation** | Validation list: grouped by severity (errors, then warnings), each row: severity icon, entity ID (mono, clickable to locate), message | Import results |

Rules:
- **No-route never draws a partial route.** The map shows only start, destination and the relevant closures.
- After a network error, keep the last route visible with a **warning banner** "This route may be out of date" and the line drawn in `map.route.stale` style.
- Never show raw error codes, stack traces or HTTP statuses to visitors. Admin views may show the error `code` in mono under the message.

### 8.4 Route state model (Navigate)

The route panel and map are always in exactly one of these states:

`Idle → Calculating → Active ⇄ Recalculating → (Active | No route | Error)`, plus the overlay condition `Stale` (live updates lost or network error while Active).

| State | Map | Panel | Banner |
|---|---|---|---|
| Idle | Floor, no route | Empty state | — |
| Calculating | Previous route dimmed, if any | Skeleton summary | — |
| Active | Route drawn | Summary + steps | — |
| Recalculating | Old route dimmed / blocked segment red | Steps disabled | Info "Updating your route…" |
| Rerouted | New route draws in; old route stale for 3 s | Steps refreshed from current step | Info "Route updated — Corridor C is closed" (dismissible) |
| No route | Start, destination, closures only | Error block | Danger, if it happened after a closure during the journey |
| Stale | Route drawn stale | Steps usable | Warning "Live updates paused" or "Route may be out of date" |

---

## 9. Interactions and Animation

### 9.1 Motion principles

Motion is used only to show (a) **where something came from**, (b) **what changed**, or (c) **that the system is working**. Nothing moves in steady state.

### 9.2 Motion tokens

| Token | Duration | Easing | Use |
|---|---|---|---|
| `motion.instant` | 80 ms | linear | Pressed states, toggles |
| `motion.fast` | 150 ms | ease-out | Hover, popovers, menus, tooltips |
| `motion.base` | 220 ms | cubic-bezier(.2,.0,.0,1) | Panels, sheet snaps, dialogs, floor change |
| `motion.route` | 600 ms max | ease-in-out | Drawing a new route on the current floor |
| `motion.camera` | 400 ms | cubic-bezier(.2,.0,.0,1) | Map pan/zoom to fit a route or step |

Never exceed **600 ms** for any UI transition.

### 9.3 Specified interactions

| Interaction | Behaviour |
|---|---|
| New route | Camera fits the route (`motion.camera`), then the line draws from start to the floor's exit/destination (`motion.route`). Markers appear with a 150 ms fade. |
| Step change | Camera pans to centre the step; if the floor changes, the floor crossfades (`motion.base`) and the floor selector updates at the same time. |
| Reroute | Blocked segment turns danger red immediately; old route switches to stale style; new route draws in; old route fades out after 3 s. |
| Floor switch (manual) | Crossfade 220 ms; camera keeps the same x/y centre and zoom. No sliding or 3D rotation in 2D mode. |
| 3D view (if built) | Entering 3D: one 400 ms camera tilt; floors are stacked with fixed separation; user-controlled orbit only — no auto-rotation. |
| Algorithm Lab replay | Settled nodes appear one at a time at the selected speed (0.5× / 1× / 4× / instant); frontier nodes shown hollow; play, pause, step ±1, jump to end. Default speed fits ≈ 5 s total. |
| Search results | Appear instantly (no stagger). |
| Sheet (mobile) | Snaps follow the finger, then settle with `motion.base`; velocity decides the target snap point. |

### 9.4 Reduced motion

When `prefers-reduced-motion: reduce` is set:
- Route appears instantly (no draw-on), camera jumps instead of animating, floor change is instant, skeleton pulse is off.
- Lab replay defaults to **step mode** (manual stepping) instead of autoplay.
- Spinners remain (they communicate state) but rotate more slowly.

### 9.5 Feedback timing

- Any user action shows visible feedback within **100 ms** (pressed state, spinner, or result).
- Optimistic UI is **not** used for routing or closures; show the confirmed server result (PRD: never mislead).

---

## 10. Responsive Behavior

### 10.1 Navigate (P-02) by breakpoint

| Breakpoint | Layout |
|---|---|
| `sm` (< 768) | Full-screen map under a 56 px top bar. **Bottom sheet** holds everything: peek = search fields (idle) or the next step (active); half = summary + step list; full = route options + full steps. Floor selector floats at the right edge above the sheet. Map controls bottom-right, above the sheet. Step controls (Previous/Next, lg buttons) sticky at the sheet bottom. |
| `md` (768–1199) | Left panel (360 px) with search, options, summary and steps stacked; map fills the rest. Floor selector top-right on the map. |
| `lg` (≥ 1200) | Left panel: search + options. Map centre. Right panel: summary + steps. The right panel is hidden until a route exists (map expands). |

### 10.2 Other screens

| Screen | `sm` | `md` | `lg` |
|---|---|---|---|
| P-01 Building select | Single-column list | 2-column cards | 3-column cards |
| P-03 Algorithm Lab | Overlay view only; metrics table below the map; replay controls sticky | Map + metrics panel below | Map(s) left (side-by-side or overlay), metrics + controls right panel |
| P-04 Login | Full width form, 16 px padding | Centred 400 px card | Same |
| Admin (P-05–P-08) | Read-mostly: stacked lists, closures can still be created and ended | Icon-rail sidebar; table above, preview below | Sidebar; table left, 2D preview right (split 50/50, resizable) |

### 10.3 Touch and input

- Touch targets ≥ **44 × 44 px** everywhere on `sm`/`md`, including map markers and table row actions.
- Kiosk/touch on large screens: controls follow touch sizes when `pointer: coarse`, regardless of width.
- Map gestures: one-finger pan, pinch zoom, double-tap zoom. Never take over page scroll outside the map area.
- Hover-only affordances are forbidden; everything shown on hover is also reachable by tap or focus.

### 10.4 Orientation and size

- Landscape phone: the sheet becomes a left side panel (max 50% width) instead of a bottom sheet.
- Support zoom to **200%** and text spacing overrides without loss of content (WCAG 1.4.4, 1.4.12); reflow at 320 px width without horizontal scrolling, except the map and data tables (1.4.10).

---

## 11. Accessibility Requirements

Target: **WCAG 2.1 AA** (PRD NFR-09). Accessibility is a core feature of this product, so these are acceptance criteria, not suggestions.

### 11.1 Perceivable

- Colour contrast as specified in §3; any new token must be checked before use.
- **Never colour alone**: blocked = colour + hatch + ✕ + text; route vs. other = colour + width + casing; Lab series = colour + shape + letter; status = colour + icon + word.
- Map text alternatives: the step list and route summary fully describe the route. The map region has an accessible name ("Floor 2 map, route shown") and a short description of what is shown (start, destination, closures on this floor).
- Floor selector buttons have names like "Floor 3, destination floor, on your route".
- Icons that carry meaning have text labels; decorative icons are hidden from assistive technology.

### 11.2 Operable

- Everything works with a keyboard: tab order follows the visual order (top bar → left panel → map → right panel).
- **Skip links**: "Skip to route steps" and "Skip to map".
- Map keyboard: arrows pan, + / − zoom, `F` fits route, `[` / `]` previous/next step, PageUp/PageDown change floor. Shortcuts listed in a help popover; they work only while the map has focus.
- Map markers are reachable by keyboard via a "Places on this floor" list next to the map (not by tabbing through every node).
- No keyboard traps; dialogs trap focus intentionally and release it on close.
- Focus is never moved unexpectedly — except: after "Get route", focus moves to the route summary heading; after a reroute, focus is **not** moved (announcement only).
- No time limits on visitor flows. Admin session expiry warns 2 minutes before and allows extending.

### 11.3 Understandable

- Consistent placement of navigation, search, floor selector and step controls on every screen that has them.
- Errors identified in text with fixes suggested (§7.2, §8.3).
- Language attribute set; instructions written in plain language (aim for reading level of about age 12).

### 11.4 Robust & assistive technology

- Live regions: route result ("Route found: 2 minutes 10 seconds, 142 metres, 1 floor change"), reroute ("Your route changed because Corridor C is closed"), connection status. Polite by default; assertive only when the active route becomes blocked.
- Native HTML elements first; ARIA patterns (combobox, tabs, dialog, switch, listbox) follow WAI-ARIA Authoring Practices.
- Test with: keyboard only, VoiceOver (iOS Safari), NVDA (Windows Firefox/Chrome), TalkBack (Android Chrome), 200% zoom, reduced motion, and a colour-vision-deficiency simulator for the map and Lab.

### 11.5 Wayfinding-specific

- Wheelchair mode is reachable in **one tap** from the Navigate screen and is visible in the route summary when on.
- The selected preference state persists for the session (and in the share URL).
- Instructions mention level changes explicitly and say which elevator/stairs to use by name.
- In wheelchair mode, inaccessible doors/edges are shown on the map with the warning badge so users understand detours.

---

## 12. Page-level Layout Guidance

Each page lists: purpose, layout, content hierarchy, key states. Component names refer to §6.

### P-01 Building select / Landing (`/`)

- **Purpose:** choose a building. Skipped automatically when only one building exists (FR-01).
- **Layout:** top bar; content column max 1200 px. Title (`type.display`: "Find your way inside"), one line of supporting text, then building cards.
- **Building card:** name (`type.h3`), number of floors, short description, "Open map" (secondary button). Whole card clickable. No images unless a real photo is provided.
- **Below the list:** a single text link "How the routing works → Algorithm Lab". No feature grids, testimonials or marketing sections.
- **States:** skeleton cards; empty (§8.2); error with Retry.

### P-02 Navigate (`/navigate?building=…`)

- **Purpose:** plan and follow a route (J1–J3).
- **Layout:** §10.1.
- **Left panel order (top to bottom):** Start search → swap button → Destination search → Route options (toggles, collapsed into a "Route options" disclosure showing active ones as chips once a route exists) → Primary "Get route" (hidden after the first route; changes recalculate automatically).
- **Right panel order:** banner slot → Route summary → Step list → sticky Previous/Next.
- **Map overlays:** floor selector (top-right), map controls (bottom-right), legend (bottom-left), off-floor connector badges, closure markers.
- **Hierarchy check:** with an active route, the current step instruction and the route line must be the two most prominent elements on screen.
- **States:** route state model §8.4; map loading; building without data.

### P-03 Algorithm Lab (`/algorithms`)

- **Purpose:** compare Dijkstra and A* on the same input (J5).
- **Layout (`lg`):** left: compact controls (building, start, destination, options, "Run comparison"); centre: map in **Side by side** (two synchronised maps — pan/zoom/floor locked together) or **Overlay** (one map, both explored sets with shapes from §3.6) via a segmented control; right: metrics table + replay controls.
- **Metrics table:** rows = metrics (Cost, Distance, Nodes explored, Edges relaxed, Path nodes, Time median of 5), columns = Dijkstra | A* | Difference. Numbers in mono, right-aligned. Better value in each row marked with a "▲ fewer" text label (not colour only).
- **Equal-cost check:** a success line "Both found routes with the same cost" or, if they differ, a danger banner "Costs differ — this indicates a routing defect" (FR-54).
- **Graph detail:** nodes and edges are always visible here (unlike Navigate), with node IDs on hover/focus.
- **States:** idle (explain in one sentence what the Lab does, plus a suggested pair "Try Main Entrance → Lab 301"); running; results; no route (same error block as Navigate).

### P-04 Admin sign-in (`/login`)

- **Purpose:** staff authentication.
- **Layout:** centred 400 px panel on `bg.canvas`: wordmark, "Staff sign in" (`type.h1`), username, password (with show/hide), primary "Sign in", link "Back to map".
- **States:** loading on submit; error "Username or password is incorrect" (doesn't say which); session expired message when redirected.

### P-05 Admin — Buildings & Floors (`/admin`)

- **Purpose:** manage buildings and floors; import/export (J6).
- **Layout:** page header (title "Buildings", primary "Import building"); building table (Name, Code, Floors, Graph version, Last updated, actions). Selecting a building opens its detail: floors table (Level, Name, Elevation, Floor plan image status) with Add floor; secondary actions Export, Edit, Delete.
- **Import flow:** dialog (640 px): file drop → "Validate" → validation list (§8.3) → if valid: summary ("3 floors, 48 nodes, 61 edges, 17 locations; 2 warnings") → primary "Import". Nothing is saved until the final confirmation.
- **States:** table states (§6.13); import validating/importing/success/failed.

### P-06 Admin — Map data (`/admin/buildings/{id}/data`)

- **Purpose:** inspect and correct nodes, edges, locations, elevator shafts.
- **Layout (`lg`):** header with building name, floor selector (inline, horizontal segmented on this page) and tabs; left half: table for the active tab with search/filter; right half: 2D preview of the selected floor showing all nodes and edges. Selecting in either highlights in both. Edit opens a side panel form (380 px) over the preview.
- **Preview overlays:** inaccessible badges, one-way arrows, elevator shaft grouping, active closures, unreachable nodes (warning badge).
- **Edit rules:** changes show the validation result inline before saving; a successful save increments the graph version shown in the header ("Graph v14").
- **States:** table/preview loading; validation errors on save; conflict on delete (§8.3 message).

### P-07 Admin — Closures (`/admin/closures`)

- **Purpose:** create and end closures quickly (J4). This is the most time-critical admin screen: creating a closure must take **≤ 4 interactions** after opening the page (target → reason → save; time defaults to now).
- **Layout:** header with primary "New closure"; filter tabs **Active · Scheduled · Ended**; table: Target (name + type icon), Floor, Reason, Starts, Ends ("No end time"), Created by, Status badge, action "End now".
- **New closure panel (side panel on `lg`, full-screen sheet on `sm`):** target type segmented control (Corridor/edge · Node · Elevator) → target picker (search or click on the 2D preview, multiple edges allowed) → reason (textarea, required) → starts (default "Now") → ends (quick picks) → primary "Save closure". The preview shows the closure applied before saving.
- **End now:** confirmation dialog stating the effect; success toast "Closure ended. Routes can use Corridor C again."
- **States:** empty (§8.2); saving; error inline.

### P-08 Admin — Activity log (`/admin/activity`) — SHOULD

- Chronological list: time (relative + absolute on hover/focus), actor, action sentence ("Ended closure on Elevator A"), entity link. Filters: action type, date range. Read-only.

### P-09 Analytics — COULD

- Not designed for MVP (PRD D-7). When designed, follow §1.3 (no generic KPI-card grids): lead with one question per chart (e.g., "Which destinations are requested most?"), use the colour, type and table rules in this document.

---

## 13. Design QA Checklist (per screen, before merge)

- [ ] Uses tokens only; no raw colours, sizes or durations.
- [ ] One primary button per view; cyan used only for route/primary/selected/focus.
- [ ] All states present: loading, empty, error, and (for Navigate) every route state in §8.4.
- [ ] Contrast checked for any new pairing; no information by colour alone.
- [ ] Keyboard path complete; focus visible; screen reader announcements correct.
- [ ] Works at 360 px, 768 px, 1280 px; touch targets ≥ 44 px on touch devices.
- [ ] Reduced motion respected; no animation > 600 ms.
- [ ] Copy follows §7.3; no internal IDs shown to visitors.
- [ ] No decoration from §1.3.

---

## 14. Design Decisions Requiring Approval

| ID | Decision | Options | Recommended |
|---|---|---|---|
| **DD-1** | Departures from Blueprint styling | (a) Remove glassmorphism, glow and decorative grid; keep navy + cyan (b) Keep Blueprint styling as written | **(a)** — better legibility, performance and accessibility |
| **DD-2** | Theme | (a) Dark only in MVP, with semantic tokens ready for light (b) Ship dark + light (c) Light only | **(a)** — matches Blueprint, halves visual QA; add light post-MVP for daylight phone/kiosk use |
| **DD-3** | Typeface | (a) Atkinson Hyperlegible Next + Mono (b) IBM Plex Sans + Mono (c) System fonts | **(a)** — designed for legibility, fits the accessibility mission |
| **DD-4** | Palette adjustments vs Blueprint | Background `#080D18`→`#0B1220`, accent `#00C8FF`→`#2EC5F0`, danger `#FF5263`→`#FF6B78`, plus new control-border and tertiary-text tokens | **Approve** — keeps the identity while meeting AA contrast on all surfaces |
| **DD-5** | Admin on mobile | (a) Read-mostly, with closures fully usable (b) Full admin on mobile (c) Desktop only | **(a)** — closures are urgent and often done on the move; data editing is desk work |
| **DD-6** | Algorithm Lab default view | (a) Overlay on one map (b) Side by side | **(a)** on `sm`/`md`, **(b)** on `lg` |
| **DD-7** | Floor selector style | (a) Vertical "elevator panel" stack (b) Horizontal tabs/dropdown | **(a)** — matches the mental model of floors; scales to ~7 floors before scrolling |
