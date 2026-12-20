# Ring indicator style — short design

## Intent

Let the user show each status bar indicator as a small ring instead of the horizontal bar. It is a display
option, next to "Show bar" / "Show percentage".

## Goals / non-goals

- Goal: a global `Line | Ring` choice for all three widgets (ctx, 5h, 7d), like the existing display options.
- Goal: existing users see no change (default `Line`).
- Non-goal: per-widget styles; changing popups or tooltips.

## Approaches

1. **Style field in `BarDisplay` + a new paint branch in `SegmentsComponent`** — picked. Reuses the existing
   display pipeline (`settings → BarDisplay → segmentsOf → Segment.Bar → paint`); one small change per layer.
2. A separate `Segment.Ring` type — rejected: the data is identical to `Segment.Bar`, only painting differs.
3. Per-widget style — rejected: the other display options are global, and nobody asked for it.

## Design

- `enum class BarStyle { LINE, RING }`; `BarDisplay(bar, percent, style = LINE)`.
- Settings state: `barStyle` (stored as the enum name, default `LINE`). Settings UI: in the Status bar group, a
  `Line / Ring` choice on the "Show bar" row, disabled when "Show bar" is off.
- `Segment.Bar` carries the style. Ring: diameter ≈ text height (~12px scaled), stroke ~2px, grey track
  (`WidgetColors.BAR_TRACK`), filled arc from 12 o'clock clockwise in the gradient colour; grey when stale.
- Bundle strings in en and uk.
- Tests: `segmentsOf` passes the style through; settings round-trip.

## Left to the builder

Exact pixel sizes and the Kotlin UI DSL control for the choice (segmented button or radio buttons).
