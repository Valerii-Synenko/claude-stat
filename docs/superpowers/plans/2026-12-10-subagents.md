# Stat Claude — Subagents in the Context Window popup Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** A "Subagents" section in the Context Window popup lists the current session's subagents; clicking a name opens a side popup with model, tokens, cost, time, type, rights, used tools and status.

**Architecture:** The snapshot gains `transcriptPath`. A pure data layer reads `<transcript without .jsonl>/subagents/agent-<id>.{meta.json,jsonl}` incrementally (byte offset per file, dedup by `message.id`), prices usage with a static table and resolves rights from custom agent `.md` frontmatter. While the popup is open, a flow polls that directory every 2 s on `Dispatchers.IO`; a Swing `SubagentsPanel` (`JBList` + side `JBPopup`) renders it under the existing HTML table.

**Tech Stack:** Kotlin, IntelliJ Platform 2025.3+ (Gradle IntelliJ Platform plugin 2.x), Gson, coroutines, JUnit 4.

**Spec:** `docs/superpowers/specs/2026-12-10-subagents-design.md`

## Global Constraints

- IDE 2025.3+. Plugin ID and package root unchanged (`io.github.valeriisynenko.claudestat`).
- UI strings only from `messages/ClaudeStatBundle.properties` (en) and `_uk` (same keys, real Ukrainian); `BundleParityTest` must pass.
- No file I/O on the EDT. Subagent files are read only while the Context Window popup is open (plus one scan when it opens), every 2 s.
- Tokens are counted once per `message.id` (last record wins).
- Unknown model id → cost `null`, never 0; UI shows `—`.
- Section hidden when there is no `transcriptPath`, no `subagents/` dir, no agents, or the "Subagents" row is off.
- 8 visible rows, then vertical scroll; popup width does not grow with long names.
- Rights: custom `.md` in `<projectDir or cwd>/.claude/agents/<agentType>.md` (wins) then `<claudeDir>/agents/<agentType>.md`; `isBuiltIn: true` → built-in; otherwise unknown.
- Commit messages: Conventional Commits (`feat: Subject`, blank line, body). Do not push.
- Tests: `./gradlew test`.

## Review Focus

1. **Transcript being written mid-line** (last line has no `\n`) → that line is not parsed or counted yet, and is counted exactly once on the next scan. Test in Task 3.
2. **Transcript shrinks or is replaced** (size < stored offset) → full re-read, no stale or doubled totals. Test in Task 3.
3. **Model not in the price table** (new model, `<synthetic>`) → cost `null`, tokens still shown, section sum includes only priced agents. Tests in Tasks 2 and 6.
4. **Current session changes while the popup is open** (user focuses another terminal) → the list switches to the new session's subagents and the side popup closes. Check in Task 8.
5. **Side popup at the right screen edge** → opens to the left of the main popup instead of off-screen. Test in Task 7.

---

### Task 1: Snapshot carries `transcriptPath`

**Files:**
- Modify: `src/main/kotlin/io/github/valeriisynenko/claudestat/data/SessionSnapshot.kt`
- Modify: `src/main/kotlin/io/github/valeriisynenko/claudestat/data/SnapshotParser.kt`
- Test: `src/test/kotlin/io/github/valeriisynenko/claudestat/data/SnapshotParserTest.kt`, `src/test/resources/statusline/full.json`

**Interfaces:**
- Produces: `SessionSnapshot.transcriptPath: String? = null` (last constructor param, default null); `SessionSnapshot.subagentsDir(): Path?` = `transcriptPath` minus `.jsonl` suffix, resolved `subagents`; null when blank, not ending in `.jsonl`, or `InvalidPathException`.

- [ ] **Step 1: Write failing tests** — add `"transcript_path": "/h/.claude/projects/p/abc.jsonl"` to `full.json`; tests `transcriptPathParsed` (equals that string), `transcriptPathMissingIsNull` (from `one-window.json`), `subagentsDirFromTranscript` (`Path.of("/h/.claude/projects/p/abc/subagents")`), `subagentsDirNullForNonJsonl` (`"x.txt"` → null).
- [ ] **Step 2: Run** `./gradlew test --tests '*SnapshotParserTest*'` — expected FAIL (unresolved `transcriptPath`).
- [ ] **Step 3: Implement** field + `o.str("transcript_path")` in `build`, and `subagentsDir()`.
- [ ] **Step 4: Run** the same command — PASS.
- [ ] **Step 5: Commit** `feat: Read transcript_path from the status line snapshot`.

### Task 2: Model pricing and display names

**Files:**
- Create: `src/main/kotlin/io/github/valeriisynenko/claudestat/logic/ModelPricing.kt`
- Test: `src/test/kotlin/io/github/valeriisynenko/claudestat/logic/ModelPricingTest.kt`

**Interfaces:**
- Produces:
  ```kotlin
  data class TokenUsage(val input: Long = 0, val output: Long = 0, val cacheWrite5m: Long = 0, val cacheWrite1h: Long = 0, val cacheRead: Long = 0) {
      val total: Long  // sum of all five
      operator fun plus(o: TokenUsage): TokenUsage
  }
  object ModelPricing {
      fun cost(modelId: String, u: TokenUsage): Double?          // null when the model is unknown
      fun cost(byModel: Map<String, TokenUsage>): Double?        // null if any model is unknown or map empty
      fun displayName(modelId: String): String                   // "claude-opus-5-5" → "Opus 5.5"; "claude-haiku-4-5-20251001" → "Haiku 4.5"; else the raw id
  }
  ```

- [ ] **Step 1: Get prices.** Invoke the `claude-api` skill and copy current $/MTok for every current Claude model (input, output, 5-minute cache write, 1-hour cache write, cache read). Key the table by model family + version (`opus-5-5`, `sonnet-5-5`, …) so dated ids (`-20251001`) match. Add a comment with the date the prices were taken.
- [ ] **Step 2: Write failing tests** — `costUsesAllFiveRates` (for one table model, 1M of each bucket equals the sum of its five rates), `datedIdMatches`, `unknownModelIsNull` (`"claude-foo-9"`, `"<synthetic>"`), `mapWithUnknownIsNull`, `emptyMapIsNull`, `displayNames` (the three cases above), `plusAndTotal`.
- [ ] **Step 3: Run** `./gradlew test --tests '*ModelPricingTest*'` — FAIL.
- [ ] **Step 4: Implement.** `displayName` regex: `^claude-([a-z]+)-(\d+)-(\d+)(?:-\d{8})?$` → capitalised family + `"$2.$3"`.
- [ ] **Step 5: Run** — PASS. **Commit** `feat: Price table and display names for Claude models`.

### Task 3: Incremental transcript reader

**Files:**
- Create: `src/main/kotlin/io/github/valeriisynenko/claudestat/data/TranscriptAccumulator.kt`
- Test: `src/test/kotlin/io/github/valeriisynenko/claudestat/data/TranscriptAccumulatorTest.kt`

**Interfaces:**
- Consumes: `TokenUsage` (Task 2).
- Produces:
  ```kotlin
  data class AgentUsage(
      val byModel: Map<String, TokenUsage>,   // model id → summed usage, one entry per message.id
      val toolCounts: Map<String, Int>,       // tool_use block name → count
      val firstAt: Instant?, val lastAt: Instant?,
  ) { companion object { val EMPTY: AgentUsage } }
  /** Stateful per file; not thread-safe; one instance per agent file. */
  class TranscriptAccumulator(private val file: Path) {
      fun read(): AgentUsage   // never throws; missing file → EMPTY
  }
  ```

Approach: keep `offset`, `size`, `mtime`; unchanged size+mtime → return cached. `size < offset` → reset all state and read from 0. Read bytes `[offset, size)`, process only up to the last `\n`, advance `offset` by the bytes consumed. Per line: `timestamp` updates first/last; for `type == "assistant"` keep `message.id → (model, usage, toolNames)` in a map (later record replaces earlier), and derive `byModel`/`toolCounts` from the map. Usage mapping: `input_tokens`, `output_tokens`, `cache_read_input_tokens`; cache writes from `cache_creation.ephemeral_5m_input_tokens` / `ephemeral_1h_input_tokens`, falling back to `cache_creation_input_tokens` as 5m when the breakdown is absent. Malformed line → skip.

- [ ] **Step 1: Write failing tests** (write JSONL to a `TemporaryFolder`):
  - `duplicateMessageIdCountedOnce` — two assistant lines, same `message.id`, same usage (input 2, output 372, 5m 33217) → `byModel["claude-haiku-5-5"]` equals that usage once.
  - `toolUsesCounted` — tool_use blocks `Read`, `Read`, `Edit` across two messages → `{Read=2, Edit=1}`; a duplicated message line does not double them.
  - `firstAndLastTimestamp`.
  - `partialLastLineWaits` — append a line without `\n`: not counted; append its `\n` + another line: both counted exactly once.
  - `truncatedFileRereads` — write 3 messages, read, overwrite with 1 smaller message → totals equal that 1 message.
  - `missingFileIsEmpty`, `malformedLineSkipped`, `cacheCreationWithoutBreakdownIs5m`.
- [ ] **Step 2: Run** `./gradlew test --tests '*TranscriptAccumulatorTest*'` — FAIL.
- [ ] **Step 3: Implement** as above.
- [ ] **Step 4: Run** — PASS. **Commit** `feat: Incremental subagent transcript reader`.

### Task 4: Agent rights from custom agent files

**Files:**
- Create: `src/main/kotlin/io/github/valeriisynenko/claudestat/data/AgentRights.kt`
- Test: `src/test/kotlin/io/github/valeriisynenko/claudestat/data/AgentRightsTest.kt`

**Interfaces:**
- Produces:
  ```kotlin
  sealed interface AgentRights {
      data object BuiltIn : AgentRights
      data class Custom(val tools: List<String>?, val permissionMode: String?) : AgentRights  // tools null → inherits all
      data object Unknown : AgentRights
  }
  object AgentRightsResolver {
      fun resolve(agentType: String?, isBuiltIn: Boolean, agentDirs: List<Path>): AgentRights  // never throws
  }
  ```
  `agentDirs` in priority order (project first). `isBuiltIn` → `BuiltIn`. `agentType` containing `:` or no file `<dir>/<agentType>.md` → `Unknown`.

- [ ] **Step 1: Write failing tests** — `builtIn`, `customCommaTools` (`tools: Read, Grep, Glob` + `permissionMode: plan` → `Custom(listOf("Read","Grep","Glob"), "plan")`), `customYamlListTools` (`tools:` then `  - Read` / `  - Bash`), `customWithoutToolsInherits` (`Custom(null, null)`), `projectDirWins`, `pluginAgentUnknown` (`"superpowers:reviewer"`), `missingFileUnknown`, `noFrontmatterIsCustomInherit`.
- [ ] **Step 2: Run** `./gradlew test --tests '*AgentRightsTest*'` — FAIL.
- [ ] **Step 3: Implement** — frontmatter = lines between a first-line `---` and the next `---`; values may be quoted.
- [ ] **Step 4: Run** — PASS. **Commit** `feat: Resolve subagent rights from custom agent files`.

### Task 5: Subagent directory scanner

**Files:**
- Create: `src/main/kotlin/io/github/valeriisynenko/claudestat/data/SubagentScanner.kt`
- Test: `src/test/kotlin/io/github/valeriisynenko/claudestat/data/SubagentScannerTest.kt`

**Interfaces:**
- Consumes: `TranscriptAccumulator`, `AgentUsage` (Task 3), `AgentRights`, `AgentRightsResolver` (Task 4).
- Produces:
  ```kotlin
  data class SubagentInfo(
      val id: String,                 // from agent-<id>.*
      val name: String,               // description, else agentType, else id
      val agentType: String?,
      val metaModel: String?,         // meta.json "model" alias (e.g. "sonnet"), fallback before first reply
      val background: Boolean,        // requestShape == "background"
      val finished: Boolean,          // meta "finished" == true
      val usage: AgentUsage,
      val rights: AgentRights,
      val startedAt: Instant,         // usage.firstAt, else earliest file mtime
  )
  class SubagentScanner(private val dir: Path, private val agentDirs: List<Path>) {
      fun scan(): List<SubagentInfo>  // sorted by startedAt, then id; never throws; missing dir → empty
  }
  ```
  Keeps one `TranscriptAccumulator` per id across calls; re-parses `meta.json` only when its mtime changes; drops ids whose files vanished.

- [ ] **Step 1: Write failing tests** — `metaAndTranscriptMerged`, `metaOnlyAgentListed` (usage EMPTY, name from description), `transcriptOnlyAgentListed` (name = id, rights Unknown), `emptyDescriptionFallsBackToType`, `sortedByStart`, `missingDirEmpty`, `accumulatorReusedAcrossScans` (append to a transcript between scans → totals grow, nothing doubled).
- [ ] **Step 2: Run** `./gradlew test --tests '*SubagentScannerTest*'` — FAIL.
- [ ] **Step 3: Implement.**
- [ ] **Step 4: Run** — PASS. **Commit** `feat: Scan a session's subagents directory`.

### Task 6: Subagent texts and the "Subagents" setting

**Files:**
- Create: `src/main/kotlin/io/github/valeriisynenko/claudestat/ui/SubagentText.kt`
- Modify: `ui/DisplayOptions.kt` (`ContextRows.subagents: Boolean = true`), `settings/ClaudeStatSettings.kt` (`ctxShowSubagents by property(true)`, wired into `contextRows`), `settings/ClaudeStatConfigurable.kt` (checkbox `tooltip.subagents` in the "contextDetails" group, `rowSubagents` like `rowCost`), both bundle files
- Test: `src/test/kotlin/io/github/valeriisynenko/claudestat/ui/SubagentTextTest.kt`, `ClaudeStatSettingsTest.kt`, `ClaudeStatConfigurableTest.kt`

**Interfaces:**
- Consumes: `SubagentInfo` (Task 5), `ModelPricing` (Task 2), `WidgetText.tokens`, `WidgetText.cost`, `WidgetText.resetsIn` (existing).
- Produces:
  ```kotlin
  object SubagentText {
      fun header(agents: List<SubagentInfo>): String            // "Subagents (36) · ~$4.80"; no "· …" when no agent has a known cost
      fun cost(a: SubagentInfo): Double?                       // ModelPricing.cost(a.usage.byModel)
      fun model(a: SubagentInfo): String?                      // display names of byModel keys joined ", ", else metaModel capitalised, else null
      fun running(a: SubagentInfo): Boolean = !a.finished
      fun detailsHtml(a: SubagentInfo, now: Instant): String   // <html> table, same look as WidgetText.contextTable
  }
  ```
  Detail rows (label keys): Model `tooltip.model`; Tokens `tooltip.tokens` (`WidgetText.tokens(total)`, then a grey second line `subagent.tokens.breakdown` = "in {0} · out {1} · cache write {2} · cache read {3}"); Cost `tooltip.cost` (`~$0.61` or `—` + `subagent.priceUnknown` naming the model); Time `subagent.time` (`resetsIn(lastAt − firstAt)`, running → until `now` + ` (subagent.running)`); Type `subagent.type` (`agentType · built-in|custom|plugin`); Rights `subagent.rights` (`subagent.rights.builtIn` = "built-in: standard tool set", Custom → tools joined or `subagent.rights.inherit` = "all tools (inherited)", plus ` · <permissionMode>`; Unknown → `subagent.rights.unknown`); Used `subagent.used` (`Read ×14, Edit ×6`, top 6 by count then name, then `+N`); Status `subagent.status` (`subagent.finished` "✓ finished" / `subagent.running` "running", plus ` · subagent.background` when background). All values HTML-escaped.

- [ ] **Step 1: Write failing tests** — `headerSumsKnownOnly`, `headerWithoutKnownCost`, `modelFromTranscriptBeatsMeta`, `modelFallsBackToMeta`, `unknownPriceShowsDash`, `usedTopSixPlusRest`, `runningTimeUntilNow`, `rightsCustomWithMode`, `nameIsEscaped` (`<b>&`); settings: default `ContextRows().subagents == true`, configurable round-trip like the existing `cost = false` test.
- [ ] **Step 2: Run** `./gradlew test --tests '*SubagentTextTest*' --tests '*ClaudeStatSettings*' --tests '*ClaudeStatConfigurable*' --tests '*BundleParityTest*'` — FAIL.
- [ ] **Step 3: Implement**, adding en + uk keys (`tooltip.subagents=Subagents` / `Субагенти`, etc.).
- [ ] **Step 4: Run** — PASS. **Commit** `feat: Subagent detail texts and a Subagents row setting`.

### Task 7: Side popup placement

**Files:**
- Modify: `src/main/kotlin/io/github/valeriisynenko/claudestat/ui/PopupPlacement.kt`
- Test: `src/test/kotlin/io/github/valeriisynenko/claudestat/ui/PopupPlacementTest.kt`

**Interfaces:**
- Produces: `fun beside(anchor: Rectangle, popup: Dimension, screen: Rectangle, gap: Int): Point` — screen coords; x = `anchor.maxX + gap` if it fits in `screen`, else `anchor.x − gap − popup.width`; y = `anchor.y` clamped into `[screen.y, screen.maxY − popup.height]`. `anchor` = main popup bounds with `y` replaced by the clicked row's screen y.

- [ ] **Step 1: Write failing tests** — `rightWhenFits`, `leftAtRightEdge`, `clampedToBottom`.
- [ ] **Step 2: Run** `./gradlew test --tests '*PopupPlacementTest*'` — FAIL.
- [ ] **Step 3: Implement.**
- [ ] **Step 4: Run** — PASS. **Commit** `feat: Place the subagent popup beside the details popup`.

### Task 8: Subagents panel in the popup

**Files:**
- Create: `src/main/kotlin/io/github/valeriisynenko/claudestat/ui/SubagentsPanel.kt`
- Modify: `ui/SegmentsComponent.kt`, `ui/ContextWidget.kt`, `ui/ProjectSessionTracker.kt`, `ui/WidgetText.kt` (`IndicatorView.subagentsDir: Path? = null`, `IndicatorView.agentDirs: List<Path> = emptyList()`, filled in `context()` only when `rows.subagents`)

**Interfaces:**
- Consumes: `SessionSnapshot.subagentsDir()` (Task 1), `SubagentScanner`/`SubagentInfo` (Task 5), `SubagentText` (Task 6), `PopupPlacement.beside` (Task 7).
- Produces:
  - `ProjectSessionTracker.subagents(dir: Path, agentDirs: List<Path>): Flow<List<SubagentInfo>>` — one `SubagentScanner`, emits `scan()` immediately then every 2000 ms, `flowOn(Dispatchers.IO)`, `distinctUntilChanged()`.
  - `ProjectSessionTracker.collectOnEdt` widened to accept `Flow<T>`.
  - `interface PopupExtra { val component: JComponent; fun dispose() }` in `SegmentsComponent.kt`; `SegmentsComponent.update(..., extraFactory: (() -> PopupExtra?)?)` — the popup body becomes the HTML label (NORTH) + `extra.component` (CENTER); extra disposed in `onClosed`; when the factory's key (the `subagentsDir`) changes while open, the old extra is disposed and replaced, then the popup is re-packed and re-anchored as today.
  - `class SubagentsPanel(project: Project, dir: Path, agentDirs: List<Path>) : PopupExtra` — header `JBLabel` (`SubagentText.header`), `JBList<SubagentInfo>` in `JBScrollPane`, `visibleRowCount = 8`, fixed preferred width equal to the HTML label's width, renderer = name (ellipsised, full name as tooltip) + `…` when running; hidden (`isVisible = false`) while the list is empty. Click → side `JBPopup` (same background/foreground constants, bold title = agent name, × button, body `JBLabel(SubagentText.detailsHtml)`), placed with `PopupPlacement.beside`; click on the selected row or Esc closes it; selection follows the open agent; each emission refreshes the open side popup's label for the same id and re-packs. `dispose()` cancels the collect job and closes the side popup.

Agent dirs computed in `ProjectSessionTracker.recompute`: `(current.projectDir ?: current.cwd)?.let { Path.of(it, ".claude", "agents") }` then `ClaudePaths().claudeDir.resolve("agents")`.

- [ ] **Step 1: Implement** the above; extract the shared header builder from `popupContent` so the side popup reuses it without the ⚙ button.
- [ ] **Step 2: Run** `./gradlew test` — all PASS.
- [ ] **Step 3: Manual check in the sandbox** (`./gradlew runIde`; to run with Air temporarily set `local(...)` in `build.gradle.kts`, never commit it). With a Claude Code session that has spawned ≥ 2 subagents (one running in background): section shows `Subagents (N) · ~$…`; > 8 agents scroll; click opens side popup to the right, again → closes; move the IDE so the popup sits at the right edge → side popup opens left; a running agent's Tokens/Time grow without reopening; switching to another session's terminal swaps the list and closes the side popup; turning off Settings → "Subagents" hides the section.
- [ ] **Step 4: Commit** `feat: Subagents list and detail popup in Context Window`.

### Task 9: Session cost vs subagents, label and changelog

**Files:**
- Modify: `ui/SubagentText.kt` (`header`), both bundle files, `CHANGELOG.md`
- Create (not committed): a script in the session scratchpad

- [ ] **Step 1: Verify** — for a session with subagents and a known snapshot `cost.total_cost_usd`, compute with a scratch script the main transcript's cost and the subagents' cost (dedup by `message.id`, same price table). Record which of `main` or `main + subagents` matches `total_cost_usd` (within ~5%).
- [ ] **Step 2: Choose the header copy** — included → `Subagents (36) · ~$4.80 of session cost` (key `subagent.header.included`); not included → `Subagents (36) · +~$4.80` (key `subagent.header.extra`). Keep only the matching key; add a one-line comment in `SubagentText.header` stating the verified fact and date. Update `headerSumsKnownOnly`.
- [ ] **Step 3: Add** a CHANGELOG "Unreleased" entry: Subagents section with per-agent model, tokens, cost, time, rights.
- [ ] **Step 4: Run** `./gradlew test` — PASS. **Commit** `feat: Clarify how subagent cost relates to session cost`.
