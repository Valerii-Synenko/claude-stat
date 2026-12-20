# Ring Indicator Style Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** A global `Line | Ring` display option that draws each status bar indicator as a small ring instead of the horizontal bar.

**Architecture:** `BarDisplay` gains a `style`; `segmentsOf` copies it into `Segment.Bar`; `SegmentsComponent` paints a ring or a line by that style. The setting is stored as an enum name in `ClaudeStatSettings.State` and edited in the Status bar group of `ClaudeStatConfigurable`.

**Tech Stack:** Kotlin, IntelliJ Platform (Swing, Kotlin UI DSL v2), JUnit 4 / `BasePlatformTestCase`.

**Spec:** `docs/superpowers/specs/2026-12-20-ring-indicator-design.md`

## Global Constraints

- Default style is `LINE`; existing users see no change.
- The style is global for all three widgets (ctx, 5h, 7d).
- Every user-visible string goes into both `ClaudeStatBundle.properties` and `ClaudeStatBundle_uk.properties`.
- Pixel sizes go through `JBUI.scale`.

## Review Focus

- An unknown stored style name (hand-edited or from a future version) → falls back to `LINE`, no exception. Test in Task 2.
- 0% → ring shows only the grey track; 100% → a full circle. Checked manually in Task 1 (paint code).
- Stale data → ring arc is grey, like the bar. Checked manually in Task 1.
- "Show bar" off → the style choice is disabled and percent-only output is unchanged. Test in Task 1 (`segmentsOf`) plus manual check in Task 2.
- HiDPI → the ring is scaled with `JBUI.scale`, its width counted in `getPreferredSize`. Checked manually in Task 1.

---

### Task 1: Ring style in the model and painting

**Files:**
- Modify: `src/main/kotlin/io/github/valeriisynenko/claudestat/ui/DisplayOptions.kt`
- Modify: `src/main/kotlin/io/github/valeriisynenko/claudestat/ui/IndicatorRendering.kt`
- Modify: `src/main/kotlin/io/github/valeriisynenko/claudestat/ui/SegmentsComponent.kt`
- Test: `src/test/kotlin/io/github/valeriisynenko/claudestat/ui/IndicatorRenderingTest.kt`

**Interfaces:**
- Produces: `enum class BarStyle { LINE, RING }`; `data class BarDisplay(val bar: Boolean = true, val percent: Boolean = true, val style: BarStyle = BarStyle.LINE)`; `Segment.Bar(val percent: Int, val color: Color, val style: BarStyle = BarStyle.LINE)`.

- [ ] **Step 1: Write the failing tests** in `IndicatorRenderingTest`:
  - `barCarriesRingStyle`: `segmentsOf(view(40), BarDisplay(bar = true, percent = true, style = BarStyle.RING))` has exactly one `Segment.Bar` with `style == BarStyle.RING`.
  - `barDefaultsToLine`: `segmentsOf(view(40), BarDisplay())` → the `Segment.Bar` has `style == BarStyle.LINE`.
  - `ringWithoutBarShowsOnlyPercent`: `BarDisplay(bar = false, percent = false, style = BarStyle.RING)` → no `Segment.Bar`, a `Segment.Text("40%")` present.
- [ ] **Step 2:** Run `./gradlew test --tests '*IndicatorRenderingTest*'` → FAIL (unresolved `BarStyle`).
- [ ] **Step 3:** Add `BarStyle` and the `style` field (with KDoc) in `DisplayOptions.kt`; add `style` to `Segment.Bar`; pass `display.style` in `segmentsOf`.
- [ ] **Step 4:** In `SegmentsComponent`, the width of a `Segment.Bar` is `barWidth` for `LINE` and `ringSize = JBUI.scale(12)` for `RING` (use it in `getPreferredSize` and in painting). Ring painting: stroke `JBUI.scale(2)` (`BasicStroke`, round caps), circle inset by half the stroke, vertically centred; track = full `drawOval` in `WidgetColors.BAR_TRACK`; fill = `drawArc(start = 90, extent = -360 * percent / 100)` in `s.color`, or `gray` when stale; skip the arc at 0%.
- [ ] **Step 5:** Run `./gradlew test --tests '*IndicatorRenderingTest*'` → PASS.
- [ ] **Step 6:** Commit: `feat: Add ring style for status bar indicators`.

### Task 2: Setting and Settings UI

**Files:**
- Modify: `src/main/kotlin/io/github/valeriisynenko/claudestat/settings/ClaudeStatSettings.kt`
- Modify: `src/main/kotlin/io/github/valeriisynenko/claudestat/settings/ClaudeStatConfigurable.kt`
- Modify: `src/main/resources/messages/ClaudeStatBundle.properties`, `src/main/resources/messages/ClaudeStatBundle_uk.properties`
- Test: `src/test/kotlin/io/github/valeriisynenko/claudestat/settings/ClaudeStatSettingsTest.kt`, `.../ClaudeStatConfigurableTest.kt`

**Interfaces:**
- Consumes: `BarStyle`, `BarDisplay(bar, percent, style)` from Task 1.
- Produces: `State.barStyle: String?` (default `"LINE"`); `ClaudeStatSettings.barDisplay` includes the style.

- [ ] **Step 1: Write the failing tests:**
  - `ClaudeStatSettingsTest.displayAndRowDefaults`: `s.barDisplay.style == BarStyle.LINE` (existing `BarDisplay(bar = true, percent = true)` equality still holds).
  - `ClaudeStatSettingsTest.unknownBarStyleFallsBackToLine`: deserialize `<State><option name="barStyle" value="SPIRAL"/></State>` → `s.barDisplay.style == BarStyle.LINE`.
  - `ClaudeStatConfigurableTest.testSavesRingStyle`: `setBarDisplay(BarDisplay(style = BarStyle.RING))`, `isModified` is true, `apply()` → `s.barDisplay == BarDisplay(style = BarStyle.RING)`; reset the setting to `LINE` at the end so other tests are unaffected.
- [ ] **Step 2:** Run `./gradlew test --tests '*ClaudeStatSettingsTest*' --tests '*ClaudeStatConfigurableTest*'` → FAIL.
- [ ] **Step 3:** `var barStyle by string("LINE")` in `State`; `barDisplay` maps it with `BarStyle.entries.firstOrNull { it.name == state.barStyle } ?: BarStyle.LINE`.
- [ ] **Step 4:** In `ClaudeStatConfigurable`: a `barStyle` local field set by `setLocalDisplay`, included in `localDisplay()`, saved in `apply()`. On the "Show bar" row add a `segmentedButton(BarStyle.entries) { text = label(it) }` bound to it, `enabledIf` the Show bar checkbox. Strings: `settings.barStyle.line=Line` / `Лінія`, `settings.barStyle.ring=Ring` / `Кільце`.
- [ ] **Step 5:** Run `./gradlew test` → all PASS.
- [ ] **Step 6:** Manual check in `runIde`: switch to Ring → all three widgets show rings at 0%, mid and high values; stale shows grey; untick Show bar → the choice is disabled.
- [ ] **Step 7:** Commit `feat: Let users pick the ring indicator style in settings` (spec and plan docs included). Do not commit `build.gradle.kts`.
