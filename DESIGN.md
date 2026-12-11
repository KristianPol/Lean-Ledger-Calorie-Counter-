---
name: LeanLedger
description: A dark, quiet calorie and workout ledger - one muted blue-grey accent in three lightness steps, hairline rules, and numbers that speak first.
colors:
  canvas: "#0f1115"
  surface: "#1a1d24"
  raised: "#262a33"
  text: "#f2f3f5"
  muted: "#9aa0ab"
  accent: "#4a6fa5"
  accent-soft: "#b4c2de"
  macro-protein: "#aab9ec"
  macro-carbs: "#7fc7ac"
  macro-fat: "#dfb273"
  chip-on: "#3a547d"
  danger: "#d49a9a"
  on-accent: "#ffffff"
typography:
  display:
    fontFamily: "-apple-system, system-ui, 'Segoe UI', Roboto, sans-serif"
    fontSize: "clamp(2.2rem, 10vw, 2.8rem)"
    fontWeight: 700
    lineHeight: 1.05
    letterSpacing: "-0.02em"
  headline:
    fontFamily: "-apple-system, system-ui, 'Segoe UI', Roboto, sans-serif"
    fontSize: "2rem"
    fontWeight: 700
    lineHeight: 1.15
    letterSpacing: "-0.01em"
  title:
    fontFamily: "-apple-system, system-ui, 'Segoe UI', Roboto, sans-serif"
    fontSize: "1.125rem"
    fontWeight: 650
    lineHeight: 1.4
  body:
    fontFamily: "-apple-system, system-ui, 'Segoe UI', Roboto, sans-serif"
    fontSize: "1rem"
    fontWeight: 400
    lineHeight: 1.4
  label:
    fontFamily: "-apple-system, system-ui, 'Segoe UI', Roboto, sans-serif"
    fontSize: "0.8rem"
    fontWeight: 400
    lineHeight: 1.4
rounded:
  card: "0.75rem"
  field: "0.5rem"
  chip: "1.25rem"
  pill: "1.75rem"
  circle: "50%"
spacing:
  space-1: "0.25rem"
  space-2: "0.5rem"
  space-3: "0.75rem"
  space-4: "1rem"
components:
  button-primary:
    backgroundColor: "{colors.accent}"
    textColor: "{colors.on-accent}"
    rounded: "{rounded.pill}"
    padding: "0.75rem 1.375rem"
    height: "3.5rem"
  button-secondary:
    backgroundColor: "{colors.raised}"
    textColor: "{colors.text}"
    rounded: "{rounded.pill}"
    padding: "0.75rem 1.375rem"
    height: "2.75rem"
  button-text:
    backgroundColor: "transparent"
    textColor: "{colors.accent-soft}"
    rounded: "{rounded.field}"
    padding: "0.5rem 0.75rem"
    height: "2.75rem"
  field:
    backgroundColor: "{colors.raised}"
    textColor: "{colors.text}"
    rounded: "{rounded.field}"
    padding: "0.625rem 0.75rem"
    height: "3rem"
  chip:
    backgroundColor: "{colors.raised}"
    textColor: "{colors.muted}"
    rounded: "{rounded.chip}"
    padding: "0.5rem 1rem"
    height: "2.5rem"
  chip-on:
    backgroundColor: "{colors.chip-on}"
    textColor: "{colors.text}"
    rounded: "{rounded.chip}"
    padding: "0.5rem 1rem"
    height: "2.5rem"
  calorie-ring:
    backgroundColor: "{colors.raised}"
    textColor: "{colors.text}"
    size: "7.5rem"
  macro-row:
    backgroundColor: "{colors.canvas}"
    textColor: "{colors.text}"
    padding: "0.625rem 0"
  week-strip:
    backgroundColor: "{colors.canvas}"
    textColor: "{colors.muted}"
    size: "2rem"
  folded-section:
    backgroundColor: "{colors.canvas}"
    textColor: "{colors.text}"
    rounded: "0"
    padding: "1rem 0"
  bottom-nav:
    backgroundColor: "{colors.canvas}"
    textColor: "{colors.muted}"
    height: "3.5rem"
  water-tile:
    backgroundColor: "{colors.raised}"
    textColor: "{colors.text}"
    rounded: "{rounded.card}"
    height: "6.5rem"
  set-table:
    backgroundColor: "{colors.surface}"
    textColor: "{colors.text}"
    rounded: "{rounded.card}"
    padding: "1rem"
---

# Design System: LeanLedger

## Overview

**Creative North Star: "The Quiet Ledger"**

LeanLedger is dark and quiet. The whole surface sits on a near-black canvas (#0f1115) and is organised by hairline rules rather than by boxes: a section is a line above it, a divider between rows, a 0.0625rem stroke in the raised tone. Nothing floats, nothing glows, and there are no shadows to create a hierarchy that the type does not already create. The app reads like a well-kept training logbook seen at night, with the day's numbers written large and everything else kept in the margins.

The accent is one muted blue-grey hue, used for anything you can act on and for active navigation. The three macros are the deliberate exception: protein is a soft lavender (#aab9ec), carbs a muted teal (#7fc7ac), fat a warm sand (#dfb273), so the three are told apart by hue, not by squinting at lightness. They are muted pastels, never neon, and they only ever colour macro swatches, bars and arcs. Red-ish is not a second accent; one soft red (#d49a9a) exists, and it appears only on cancel and delete text and on a balance that has gone over.

The system is one-handed and typographic. The calorie balance is the loudest thing on any screen at clamp(2.2rem, 10vw, 2.8rem); everything else is 1rem body, 0.8rem labels. Numbers are tabular throughout so a column of calories does not jitter as it changes, and copy is sentence case, plain and unhurried, with no hype and no gamified pressure. Every tappable thing is at least 2.75rem in both directions, and nothing is ever signalled by colour alone: every bar carries a text label beside it.

**Key Characteristics:**
- Hairline rules instead of cards; depth comes from three dark tonal steps, never from shadow.
- One accent hue in three lightness steps; the deep accent is reserved for actions.
- The big calorie number is the only loud element on a screen.
- Tabular numerals everywhere a figure can change.
- Everything sized in rem, nothing in px.

## Colors

A near-black canvas with two lifted tonal steps and a single muted blue-grey accent family.

### Primary
- **Accent** (#4a6fa5): the deep step of the one accent hue. It fills the primary button, the water fill, the central add button in the nav, and the fill of every progress bar. It is reserved for things you can act on or watch fill.

### Secondary
- **Accent Soft** (#b4c2de): the light step of the same hue. It carries links, the active nav label, exercise titles inside a workout sheet, and the checkmark of a done set. It is text, never a fill.
- **Chip On** (#3a547d): the selected state of a meal or segment chip - a darker wash of the accent, so a selection reads as "on" without a new hue.

### Tertiary
- **Macro Protein** (#aab9ec), **Macro Carbs** (#7fc7ac), **Macro Fat** (#dfb273): three distinct, muted hues — lavender, teal, sand — used only for macro swatches, bars and arcs. They are never the only signal: the three are always named in text beside the colour.

### Neutral
- **Canvas** (#0f1115): the page and every unfilled area behind a sheet.
- **Surface** (#1a1d24): the one step above the canvas - cards, sheets, and the workout lift cards.
- **Raised** (#262a33): inputs, tracks, bar troughs, ghost buttons and the empty part of the water tile.
- **Text** (#f2f3f5): every primary word on the canvas.
- **Muted** (#9aa0ab): secondary text, inactive nav, column heads, and previous-session figures. Not lightened further - the contrast already passes.
- **Danger** (#d49a9a): the only red-ish value, for cancel and delete text and for a balance that has gone over. Never a background, never a bar.

### Named Rules
**The One Hue Rule.** There is exactly one accent hue in the system. Anything that must be told apart - the three macros, the active nav item, a selected chip - does so by lightness, not by hue. Do not add a second hue.

**The Deep Accent Is For Action Rule.** The deep accent fill appears only on controls you can act on and on fills that grow (the water, the bars). Text that merely links uses the soft accent.

**The Red Is Text Rule.** The soft red is only ever a text colour on cancel and delete actions, and on a figure that has gone over its target. It is never a fill and never a bar.

## Typography

**Display Font:** -apple-system, system-ui, "Segoe UI", Roboto, sans-serif
**Body Font:** -apple-system, system-ui, "Segoe UI", Roboto, sans-serif
**Label/Mono Font:** none - the system stack throughout, with tabular numerals on figures

**Character:** One voice, one family, no display cut. The system stack is used so the app inherits the device's own numerals and never loads a webfont. Hierarchy is carried by size, weight (400 / 600 / 650 / 700 / 800) and colour, never by a second typeface.

### Hierarchy
- **Display** (700, clamp(2.2rem, 10vw, 2.8rem), 1.05): the calorie balance - "1,880" with "kcal left" beneath it. It is the only text allowed to fill its screen. Turns to the danger colour when the balance goes negative.
- **Headline** (700, 2rem, 1.15): the screen title - "Today", "Workout", "Food", "Profile".
- **Title** (650, 1.125rem, 1.4): section headings and exercise names, including the accent-soft exercise title inside a workout card.
- **Body** (400, 1rem, 1.4): all running copy, at most one short paragraph per idea. No measure rule is needed - the layout is a single 24.375rem column.
- **Label** (400, 0.8rem, 1.4): field labels, macro captions and secondary figures, in muted colour.
- **Figure** (650, tabular numerals): any standalone number - a balance on a row, a macro total, a set's weight and reps. Tabular numerals are set on the body so figures do not shift as they update.

### Named Rules
**The Number Speaks First Rule.** The display size is reserved for the calorie balance. No other element on any screen uses the display ramp, and a screen has exactly one of them.

**The Sentence Case Rule.** All copy is sentence case, in plain British English, with no hype and no gamified pressure. The app says "estimates", never "advice".

## Layout

A single column that never exceeds 24.375rem (a phone width), centred, with 1rem side padding. The bottom navigation is fixed to the bottom of that column; the app shell reserves 5.5rem at the foot so nothing hides behind it, plus the device's safe-area insets at the top and bottom. Sheets are bottom sheets of the same 24.375rem measure, with a 0.75rem radius on the top two corners only, rising to a full-height sheet with no radius for the full-screen flows (add food, active workout).

Spacing is a four-step rem scale: 0.25rem, 0.5rem, 0.75rem, 1rem. Rows sit 0.625rem apart vertically, sections 1rem, and the home screen's sections get more air (1.375rem) than the other screens. Everything else is expressed in rem - no px anywhere, including media queries and generated tokens.

Density is quiet but not sparse: a section is a hairline plus 1rem of air, not a padded box. Two-column grids appear only where a value pair must be compared side by side - the three macro cells, the four share-of-targets cells, the three-up stat strip, each column separated by a hairline.

**The Finger Rule.** Nothing tappable is smaller than 2.75rem in either direction. Icon-only buttons are square and carry an accessible name.

## Elevation & Depth

There are no shadows in this system. Depth is entirely tonal: the canvas sits below the surface, the surface below the raised tone, and structure is drawn with a 0.0625rem hairline in the raised tone. A card is a surface with a hairline above it; a sheet is a surface lifted by a 60% black scrim behind it.

### Shadow Vocabulary
- None. The only soft dark in the system is the scrim behind a sheet (rgb(0 0 0 / 0.6)) and the text shadow on the water percentage (0 0.1rem 0.4rem rgb(0 0 0 / 0.6)), which exists so the number reads over both the filled and empty part of the tile.

### Named Rules
**The Flat By Default Rule.** Surfaces are flat at rest. A surface lifts only by moving one tonal step up, never by gaining a shadow.

## Shapes

One radius family, small and consistent. Cards and sheets use 0.75rem. Inputs and media use 0.5rem. Buttons are pills at 1.75rem, chips at 1.25rem. Round elements - the day circle in the week strip, the round add button, the nav add button - are true circles. Progress bars and their troughs are capsules (0.125rem to 0.1875rem). Hairlines are 0.0625rem.

The only free-form silhouette in the system is the water tile: a 6.5rem-tall rounded rectangle that reads as a vessel because a fill climbs inside it with two wave edges drifting over the surface.

## Components

### Buttons
- **Shape:** fully rounded pill (1.75rem radius).
- **Primary:** the deep accent fill with white text, 0.75rem 1.375rem padding, 3.5rem tall, weight 600. One per screen at most - the main action.
- **Secondary:** the raised tone with body text, the same pill and padding, 2.75rem tall minimum.
- **Text:** no fill, soft accent text, 0.5rem 0.75rem padding, still 2.75rem tall so it stays a real target. A secondary text variant uses muted text; a danger variant uses the soft red.
- **Hover / Focus:** there is no hover state on touch. Focus is a 0.125rem soft-accent outline at 0.125rem offset with a 0.25rem radius. Pressed, a button scales to 0.97. Disabled is 0.4 opacity with a default cursor.

### Chips
- **Style:** a segment button - raised fill, muted text, 1.25rem radius, 0.5rem 1rem padding, 2.5rem tall, wrapped in a row with 0.375rem gaps.
- **State:** the selected chip takes the chip-on wash with body text.

### Fields
- **Style:** full-width raised fill with a 0.0625rem raised-toned border, 0.5rem radius, 0.625rem 0.75rem padding, 3rem tall.
- **Focus:** the global focus outline in soft accent.
- **Disabled:** 0.4 opacity. Checkboxes take the accent as their accent colour and are 1.5rem square.

### Cards / Containers
- **Corner Style:** 0.75rem for filled cards and sheets; a plain section in the page flow has no radius at all, only a hairline above it.
- **Background:** surface (#1a1d24) for filled cards and sheets; the canvas for sections.
- **Shadow Strategy:** none - see Elevation & Depth.
- **Border:** a 0.0625rem hairline in the raised tone along the top edge of a section, and between rows.
- **Internal Padding:** 1rem on a filled card; 1rem above and below a section, 1.375rem on the home screen.

### Navigation
- **Style:** a fixed bar of four destinations - Home, Workout, Food, Profile - on the canvas with a hairline above it. Each is a 1.5rem inline SVG icon over a 0.6875rem label, 3.5rem tall.
- **States:** inactive is muted; active is the soft accent with weight 700 and the page's own icon plate.
- **Mobile treatment:** it is the only fixed element; safe-area padding is added at its foot.

### Calorie Ring
- **Shape:** a 7.5rem SVG circle, 180-unit viewBox, a 16-unit raised-toned track.
- **Colour:** the arc is drawn in macro order - protein, carbs, fat, then the accent for the remainder - each arc round-capped and layered longest-first so the joins stay clean. A balance over target turns the centred figure to the soft red.
- **Behaviour:** it carries a spoken summary ("1,975 of 2,300 calories eaten"), so the number is never colour-only.

### Macro Row Group
- **Style:** a swatch (0.5rem square, 0.125rem radius), a name, and a right-aligned figure, with a hairline between rows.
- **Bars:** a 0.375rem capsule trough in the raised tone with a fill in the macro's own shade; every bar sits under its own text label and value.

### Week Strip
- **Shape:** seven columns, Monday to Sunday, each a 2rem circle with a 0.125rem raised-toned ring.
- **States:** a day with food logged is washed with 22% of the soft accent and carries a check; today is ringed in the soft accent; the day letter of today takes the soft accent.

### Folded Section
- **Shape:** a native details element with a hairline above it, no radius, and a summary row at least 2.75rem tall holding the heading and a 1.125rem chevron.
- **State:** the chevron rotates 90° when open; the open/closed set is remembered so a re-render does not collapse the section.

### Bottom Navigation
- Four destinations plus a centred round add button (2.75rem circle, accent fill) in the flows that need it. See Navigation.

### Water Tile
- **Shape:** a 6.5rem-tall 0.75rem-radius vessel in the raised tone, overflow hidden.
- **Behaviour:** a fill anchored to the bottom whose height is the percentage of the goal, in the accent, easing over 0.9s so adding a glass reads as pouring. Two wave edges, each an SVG twice the width of the tile, drift in opposite directions at different speeds (3.2s and 5s) so the surface never loops visibly. The percentage is centred over the whole tile in bold white with a soft dark shadow. The wave animation stops under prefers-reduced-motion.

### Set Table
- **Shape:** a five-column grid - set number (2.5rem), previous, kg, reps, done (2.75rem) - inside a surface card with a 0.75rem radius.
- **Typography:** the column heads are 0.6875rem, weight 600, muted; the set number and the previous result are 0.875rem muted, with the previous shown as "kg × reps" or a dash.
- **Inputs:** two raised fields per row, 2.5rem tall, centred, at the row's smaller scale. The done button is a 2.75rem square with a 0.625rem radius in the raised tone, turning to the soft accent with dark ink when the set is done; a done row's number and inputs drop to 0.6 opacity.

## Do's and Don'ts

### Do:
- **Do** keep every measurement in rem, and use the four-step spacing scale (0.25 / 0.5 / 0.75 / 1rem) before inventing a new gap.
- **Do** give every tappable thing a 2.75rem minimum in both directions.
- **Do** label every bar, arc and swatch with text so nothing is carried by colour alone.
- **Do** set figures in tabular numerals so a changing number does not shift the layout.
- **Do** draw structure with the 0.0625rem hairline in the raised tone before you reach for a filled box.
- **Do** put the display ramp on the calorie balance and nowhere else.

### Don't:
- **Don't** use the macro hues for anything but macros, and don't brighten them into neon. The accent stays the only hue that means "press".
- **Don't** use the deep accent as a text colour or on a non-interactive surface.
- **Don't** introduce shadows, glows or gradients; depth is tonal.
- **Don't** write px in any stylesheet, inline style or media query.
- **Don't** put more than one primary button on a screen, and don't shrink a control below the tap minimum to fit a layout.
