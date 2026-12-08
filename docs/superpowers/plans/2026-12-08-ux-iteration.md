# Stat Claude — UX iteration 2 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Three separately hideable bar widgets (ctx, 5h, 7d) with a smooth green→yellow→orange→red colour, table tooltips, a clearer settings page, the "Stat Claude" name, a simpler description and a plugin icon.

**Architecture:** A pure colour model (`ColorStops` → palette position 0..3) replaces the two-level `Severity`/`Thresholds`; settings store three stops per group; `WidgetText` builds one view per indicator; the tracker publishes three view flows; three `CustomStatusBarWidget`s render a bar + percent via `SegmentsComponent`, interpolating `JBColor`s.

**Tech Stack:** Kotlin, IntelliJ Platform 2026.2 (Gradle IntelliJ Platform plugin 2.x), JUnit 4, Kotlin UI DSL.

**Spec:** `docs/superpowers/specs/2026-12-08-ux-iteration-design.md` (base spec: `docs/superpowers/specs/2026-12-07-claude-usage-widget-design.md`)

## Global Constraints

- Plugin name `Stat Claude`; plugin ID unchanged `io.github.valeriisynenko.claudestat`; package root unchanged.
- Defaults: Context Yellow from 70, Orange from 85, Red from 95. Limits (5h and 7d shared) Yellow from 75, Orange from 90, Red from 97.
- Green until `yellow − 20`, then blends to yellow at `yellow`, to orange at `orange`, to red at `red`; ≥ red stays red.
- Percent text uses the bar colour only when percent ≥ yellow; otherwise default text colour.
- Validation: each value 1..100 and yellow < orange < red.
- Base colours (dark/light may be tuned): green #59a869, yellow #e0b84f, orange #e67e22, red #f75464; colours via `JBColor`.
- Widget order ctx, 5h, 7d; menu names "Stat Claude: Context", "Stat Claude: 5-hour limit", "Stat Claude: 7-day limit".
- ctx is never hidden on a file tab; tooltip always names the shown session.
- UI strings only from `messages/ClaudeStatBundle.properties` (en) and `_uk` (same keys, real Ukrainian).
- No migration of persisted thresholds (plugin unpublished). Do not push.
- Tests: `./gradlew test`.

## Review Focus

1. **Stops equal or out of order** (e.g. yellow 90, orange 85 typed in settings) → `apply()` rejects; `colorPosition` must still never divide by zero or throw for any stored values. Test in Task 1.
2. **Percent null, negative, > 100** → bar clamps to 0..100, `—` shown for null, colour position computed on the clamped value. Tests in Tasks 1 and 3.
3. **Theme switch light↔dark while widgets are shown** → colours resolve at paint time (JBColor), not cached as AWT `Color`. Check in Task 4.
4. **Old `claudeStat.xml` from the 0.1.0 sandbox** with `ctxWarn`/`limCritical` keys → ignored, new defaults used, no exception. Test in Task 2.
5. **Session name with HTML** (`<b>`, `&`) in the new table tooltip → escaped. Test in Task 3.

---

### Task 1: Colour model

**Files:**
- Modify: `src/main/kotlin/io/github/valeriisynenko/claudestat/logic/Severity.kt` (keep `STALE_AFTER`, `OTHER_SESSION_WINDOW`, `isStale`, `formatAge`; replace `Severity`, `Thresholds`, `severityOf`)
- Test: `src/test/kotlin/io/github/valeriisynenko/claudestat/logic/SeverityTest.kt` (rename to `ColorModelTest.kt`)

**Interfaces:**
- Produces:
  ```kotlin
  data class ColorStops(val yellow: Int, val orange: Int, val red: Int)
  enum class Zone { GREEN, YELLOW, ORANGE, RED }
  fun zoneOf(percent: Int?, s: ColorStops): Zone                 // null → GREEN; >= red RED; >= orange ORANGE; >= yellow YELLOW
  fun colorPosition(percent: Int?, s: ColorStops): Double         // 0.0 green … 1.0 yellow … 2.0 orange … 3.0 red; null → 0.0
  const val GREEN_BLEND_SPAN = 20
  ```
  `colorPosition`: clamp percent to 0..100; `p <= yellow − 20` → 0; then linear to 1 at `yellow`, to 2 at `orange`, to 3 at `red`; ≥ red → 3. Degenerate spans (equal stops) jump to the higher value, never NaN.

- [ ] **Step 1: Write tests:** with `ColorStops(70,85,95)`: `colorPosition(50)==0.0`, `(60)==0.5`, `(70)==1.0`, `(77.5→77)` between 1 and 2, `(85)==2.0`, `(90)==2.5`, `(95)==3.0`, `(120)==3.0`, `(-5)==0.0`, `(null)==0.0`; `zoneOf` 69/70/85/95 → GREEN/YELLOW/ORANGE/RED; degenerate `ColorStops(80,80,80)`: positions are finite and `(80)==3.0`, `(79)` in [0,1]; `isStale`/`formatAge` tests kept.
- [ ] **Step 2: Run** `./gradlew test --tests '*ColorModelTest'` — Expected: FAIL (unresolved).
- [ ] **Step 3: Implement**; remove `Severity`/`Thresholds`/`severityOf` and fix compile errors in callers minimally (callers are rewritten in Tasks 2–4; keep the build green with temporary adapters only if needed, deleted by Task 4).
- [ ] **Step 4: Run** `./gradlew test` — Expected: PASS.
- [ ] **Step 5: Commit** `feat: smooth four-colour model`.

### Task 2: Settings model and page

**Files:**
- Modify: `src/main/kotlin/io/github/valeriisynenko/claudestat/settings/ClaudeStatSettings.kt`, `ClaudeStatConfigurable.kt`, both bundles
- Test: `src/test/kotlin/io/github/valeriisynenko/claudestat/settings/ClaudeStatConfigurableTest.kt`, new `ClaudeStatSettingsTest.kt`

**Interfaces:**
- Consumes: `ColorStops` (Task 1).
- Produces:
  ```kotlin
  class State : BaseState() { var ctxYellow by property(70); var ctxOrange by property(85); var ctxRed by property(95)
                               var limYellow by property(75); var limOrange by property(90); var limRed by property(97)
                               var onboardingDismissed by property(false) }
  val contextStops: ColorStops; val limitStops: ColorStops
  internal fun ClaudeStatConfigurable.setStops(ctx: ColorStops, lim: ColorStops)   // test hook, replaces setThresholds
  ```
  Page per spec §6: groups "Context window usage" and "Usage limits (5-hour and 7-day)", each with one hint line and three rows "Yellow from / Orange from / Red from" (coloured dot + int field + "%") and a gradient preview strip (a small `JComponent` painting the same interpolation as the widgets — reuse Task 4's colour function if available, else paint via `colorPosition` + a local palette and let Task 4 switch it to the shared one); section "Claude Code connection" with status dot + text ("Connected — Claude Code sends usage data to this plugin." etc.), Disconnect/Connect, Keep my statusLine (REPLACED_EXTERNALLY only, as now), and hint "To hide a single indicator, right-click the status bar." `apply()` throws `ConfigurationException` unless all values 1..100 and yellow < orange < red, saving nothing.

- [ ] **Step 1: Write tests:** defaults → `contextStops == ColorStops(70,85,95)`, `limitStops == ColorStops(75,90,97)`; `loadState` of a State parsed from XML `<option name="ctxWarn" value="60"/>` (old key) → no exception, defaults kept; configurable `setStops(ColorStops(60,80,90), ColorStops(70,85,95))` + `apply()` → saved; `ColorStops(85,80,95)` → `ConfigurationException`, nothing saved; `ColorStops(0,50,60)` → exception; `keepButtonVisible` tests kept.
- [ ] **Step 2: Run** `./gradlew test --tests '*settings*'` — Expected: FAIL.
- [ ] **Step 3: Implement** (en + uk bundle keys; remove obsolete threshold keys from both bundles).
- [ ] **Step 4: Run** `./gradlew test` — Expected: PASS.
- [ ] **Step 5: Commit** `feat: three colour stops per group on a clearer settings page`.

### Task 3: Views and table tooltips

**Files:**
- Modify: `src/main/kotlin/io/github/valeriisynenko/claudestat/ui/WidgetText.kt`, both bundles
- Test: `src/test/kotlin/io/github/valeriisynenko/claudestat/ui/WidgetTextTest.kt`

**Interfaces:**
- Consumes: `ColorStops`, `zoneOf`, `colorPosition` (Task 1); `SessionSnapshot`, `LimitWindow`, `Limits`, `BridgeStatus` (existing).
- Produces:
  ```kotlin
  data class IndicatorView(
      val label: String,            // "ctx" / "5h" / "7d"
      val percent: Int?,            // clamped 0..100; null → shows "—"
      val colorPosition: Double,    // 0..3
      val colored: Boolean,         // percent >= yellow → text uses bar colour
      val stale: Boolean, val staleAge: String?,   // e.g. "2h"
      val warnOthers: Boolean,      // ctx only
      val notConnected: Boolean,    // ctx only → renders "ctx ⚙"
      val tooltipHtml: String,
  )
  object WidgetText {
      fun context(current: SessionSnapshot?, others: List<SessionSnapshot>, othersOver: List<SessionSnapshot>, s: ColorStops, now: Instant, bridge: BridgeStatus, overridden: Boolean): IndicatorView
      fun limit(kind: LimitKind, w: LimitWindow?, updatedAt: Instant?, s: ColorStops, now: Instant): IndicatorView
      fun tokens(n: Long): String; fun resetsIn(d: Duration): String
  }
  enum class LimitKind { FIVE_HOUR, SEVEN_DAY }
  ```
  Tooltips (spec §5), HTML table with two columns (`<table>` with key cells in a muted colour), English keys:
  - context header `Context Window Usage · <session name>` (fallback to session id prefix if no name); rows Full (● coloured dot + %), Tokens, Model, Updated; then "Other sessions" rows (⚠ for ≥ yellow), max 5; override hint row when `overridden`; not-connected tooltip as now.
  - limit header `5-hour limit` / `7-day limit`; rows Used (● + %), Resets (`in 1 h 12 min`), Updated. No window → header + "No data yet" row.
  Escape every dynamic string.

- [ ] **Step 1: Write tests:** 42% ctx → label "ctx", percent 42, `colored=false`; 88% → `colored=true`, position in (2,3); null → percent null; 130% → 100; header contains "Context Window Usage" and the session name; session name `<b>&x` appears escaped (`&lt;b&gt;&amp;x`); other session at 91% → tooltip contains "⚠" and "91%"; `limit(FIVE_HOUR, LimitWindow(94, now+72m), now-2m, ColorStops(75,90,97), now)` → label "5h", colored, tooltip contains "5-hour limit", "Resets", "in 1 h 12 min"; `limit(SEVEN_DAY, null, …)` → percent null, tooltip "7-day limit"; stale (updated 2 h ago) → `stale` and `staleAge=="2h"`; `NOT_CONNECTED` → `notConnected`.
- [ ] **Step 2: Run** `./gradlew test --tests '*WidgetTextTest'` — Expected: FAIL.
- [ ] **Step 3: Implement** (en + uk keys, BundleParityTest stays green).
- [ ] **Step 4: Run** `./gradlew test` — Expected: PASS.
- [ ] **Step 5: Commit** `feat: per-indicator views and table tooltips`.

### Task 4: Three bar widgets with smooth colour

**Files:**
- Modify: `src/main/kotlin/io/github/valeriisynenko/claudestat/ui/ProjectSessionTracker.kt`, `SegmentsComponent.kt`, `ContextWidget.kt`
- Replace: `LimitsWidget.kt` → `LimitWidgets.kt` (FiveHourWidget/Factory + SevenDayWidget/Factory sharing one implementation)
- Modify: `src/main/resources/META-INF/plugin.xml` (three `statusBarWidgetFactory` ids `ClaudeStat.Context`, `ClaudeStat.FiveHour`, `ClaudeStat.SevenDay`; order ctx → 5h → 7d, anchored as now before `Position`), both bundles (widget display names)
- Test: `src/test/kotlin/io/github/valeriisynenko/claudestat/ui/WidgetFactoriesTest.kt`, new `WidgetColorsTest.kt`

**Interfaces:**
- Consumes: `IndicatorView`, `WidgetText.context/limit`, `LimitKind` (Task 3); `ClaudeStatSettings.contextStops/limitStops` (Task 2); `colorPosition` (Task 1).
- Produces:
  ```kotlin
  // ProjectSessionTracker
  val context: StateFlow<IndicatorView>; val fiveHour: StateFlow<IndicatorView>; val sevenDay: StateFlow<IndicatorView>
  // SegmentsComponent.kt
  internal object WidgetColors { fun at(position: Double): JBColor }   // interpolates the four base JBColors (light+dark pairs), resolved at paint time
  ```
  Each widget renders `label [bar] N%` (bar 44 px as now; percent text coloured with `WidgetColors.at(pos)` only when `colored`); `—` when percent null; stale → muted italic + `·2h`; ctx `notConnected` → `ctx ⚙` with click-to-connect (as now); ctx ⚠ suffix when `warnOthers`. Remove the old `LimitsView`/combined limits widget and any temporary adapters from Task 1. Settings preview strip (Task 2) switches to `WidgetColors.at`.

- [ ] **Step 1: Write tests:** `WidgetColorsTest`: `at(0.0)` equals green, `at(3.0)` equals red, `at(1.5)` RGB lies strictly between yellow and orange per channel (light theme values), `at(-1.0)`=green, `at(9.0)`=red; `WidgetFactoriesTest`: the three ids are registered, in plugin.xml order ctx, 5h, 7d, each `isAvailable` and display names equal the bundle values "Stat Claude: Context" / "Stat Claude: 5-hour limit" / "Stat Claude: 7-day limit".
- [ ] **Step 2: Run** `./gradlew test --tests '*.ui.*'` — Expected: FAIL.
- [ ] **Step 3: Implement.**
- [ ] **Step 4: Run** `./gradlew test buildPlugin` — Expected: PASS / BUILD SUCCESSFUL.
- [ ] **Step 5: Commit** `feat: three separately hideable bar widgets with smooth colour`.

### Task 5: Name, description, icon

**Files:**
- Modify: `src/main/resources/META-INF/plugin.xml` (`<name>Stat Claude</name>`), both bundles (`plugin.name`, `settings.title`, notification title → "Stat Claude"), `README.md` (title, description block = spec §7 text verbatim from the approved mock: tagline, What you get, Setup, What happens when you connect, Privacy, "Not affiliated with Anthropic. Usage limits require a Claude Pro or Max plan."; rest of README: rename, Settings path "Settings → Tools → Stat Claude"), `CHANGELOG.md` (Unreleased: the iteration's changes)
- Create: `src/main/resources/META-INF/pluginIcon.svg`, `pluginIcon_dark.svg` (40×40: ring r=14 stroke 4.5 with gradient #59a869 → #e0b84f → #e67e22 → #f75464 over a track (#d9dbe0 light / #43454a dark), arc ≈ 75% starting at 12 o'clock, centre `>_` drawn as paths in #3c3f41 light / #dfe1e5 dark — geometry from the approved mock)
- Test: `src/test/kotlin/io/github/valeriisynenko/claudestat/PluginDescriptorTest.kt`

- [ ] **Step 1: Write tests:** both icon files exist on the classpath, parse as XML, have `width="40" height="40"`; bundle `plugin.name == "Stat Claude"` and `settings.title == "Stat Claude"`; no bundle value in either file contains a lone `&` (regex `&(?!&)`), because `&` is a mnemonic in display names.
- [ ] **Step 2: Run** `./gradlew test --tests '*PluginDescriptorTest'` — Expected: FAIL.
- [ ] **Step 3: Implement.**
- [ ] **Step 4: Run** `./gradlew test patchPluginXml buildPlugin` and inspect `build/tmp/patchPluginXml/plugin.xml` — Expected: description contains "What you get" and contains neither `&amp;amp;` nor the text `amp;` outside an entity; `<name>Stat Claude</name>`.
- [ ] **Step 5: Run** `./gradlew verifyPlugin` — Expected: Compatible on all recommended IDEs.
- [ ] **Step 6: Commit** `feat: rename to Stat Claude, simpler description, plugin icon`.
