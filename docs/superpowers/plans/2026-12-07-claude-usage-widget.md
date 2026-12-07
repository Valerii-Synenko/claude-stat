# Context & Limits for Claude Code — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** JetBrains plugin with two status bar widgets — Claude Code context fill of the current session and 5h/7d subscription limits — fed by a statusLine bridge script.

**Architecture:** A POSIX `bridge.sh` registered as Claude Code's `statusLine` writes each stdin JSON to `<data>/sessions/<session_id>.json` and runs the user's original statusline command. An application service polls that folder into immutable snapshots; pure selector/resolver functions pick the session for each project (following the selected Air tab via reflection when possible) and compute the limits; two `CustomStatusBarWidget`s render them.

**Tech Stack:** Kotlin, IntelliJ Platform Gradle Plugin 2.x, JUnit 4 (template's), Gson (bundled with the platform — do not add a dependency), Kotlin UI DSL for settings.

**Spec:** `docs/superpowers/specs/2026-12-07-claude-usage-widget-design.md`

## Global Constraints

- Plugin ID `io.github.valeriisynenko.claudestat`; name `Context & Limits for Claude Code`; vendor `Valerii Synenko`; Kotlin root package `io.github.valeriisynenko.claudestat`.
- Only dependency: `<depends>com.intellij.modules.platform</depends>`. No dependency on Air; Air access is reflection only and must never throw out of plugin code.
- No network, no reading credentials/keychain.
- `<data>` = `$CLAUDE_CONFIG_DIR/claude-stat` if `CLAUDE_CONFIG_DIR` is set, else `~/.claude/claude-stat`. Claude settings file = `$CLAUDE_CONFIG_DIR/settings.json` or `~/.claude/settings.json`.
- Thresholds (defaults, user-editable): context warn 70, critical 85; limits warn 75, critical 90. Severity: `< warn` NORMAL, `>= warn` WARNING, `>= critical` CRITICAL.
- Stale after 30 minutes without update. "Other session" ⚠ considers sessions updated within the last 24 hours. Session files older than 7 days are deleted.
- Poll `<data>/sessions` every 2 s; UI tick every 60 s.
- Bridge always exits 0 and its failures never suppress the original command's output.
- UI strings only from `messages/ClaudeStatBundle.properties` (English) and `ClaudeStatBundle_uk.properties` (Ukrainian); both have the same keys.
- Notification group id `ClaudeStat`.
- Tests: `./gradlew test`. Pure logic tests are plain JUnit 4 (`org.junit.Test`), platform tests extend `BasePlatformTestCase`.

## Review Focus

1. **Half-written session file** (Claude Code writes while the plugin reads) → the previous snapshot for that session must stay; never drop or blank the widget. Test in Task 5.
2. **Paths with spaces** (Windows `C:\Users\John Doe`, `CLAUDE_CONFIG_DIR` with spaces) → the `statusLine.command` written to settings must be quoted and still run. Test in Task 7.
3. **Original statusline commands with pipes, quotes, `npx`, and non-ASCII stdin** (Cyrillic `session_name`) → output passes through byte-identical. Test in Task 6.
4. **Project path variants** — trailing slash, symlinked root (`/tmp` vs `/private/tmp` on macOS), Windows separators → still matched as the same project. Test in Task 4.
5. **Numeric shapes** — `used_percentage` as a float (`7.5`) or `null`, `resets_at` in the past → rounded display / `ctx —` / window hidden, never a crash. Tests in Tasks 3 and 4.

---

### Task 1: Rename the template and remove demo code

**Files:**
- Modify: `gradle.properties` (`group = io.github.valeriisynenko.claudestat`, `version = 0.1.0`, `pluginRepositoryUrl = https://github.com/Valerii-Synenko/claude-stat`)
- Modify: `settings.gradle.kts` (`rootProject.name = "claude-stat"`)
- Modify: `src/main/resources/META-INF/plugin.xml` (id, name, vendor, description per Global Constraints; remove template extensions; `<resource-bundle>messages.ClaudeStatBundle</resource-bundle>`; `<notificationGroup id="ClaudeStat" displayType="BALLOON"/>`)
- Delete: `src/main/kotlin/org/jetbrains/plugins/template/**`, `src/test/kotlin/org/jetbrains/plugins/template/**`, `src/test/testData/**`, `src/main/resources/messages/MyBundle.properties`, `.github/workflows/template-cleanup.yml`, `.github/workflows/template-verify.yml`
- Create: `src/main/kotlin/io/github/valeriisynenko/claudestat/ClaudeStatBundle.kt`, `src/main/resources/messages/ClaudeStatBundle.properties`, `src/main/resources/messages/ClaudeStatBundle_uk.properties`
- Modify: `CHANGELOG.md` (Unreleased: "Initial version"), `README.md` (one-paragraph description between the template's `<!-- Plugin description -->` markers — the build reads it)
- Test: `src/test/kotlin/io/github/valeriisynenko/claudestat/BundleParityTest.kt`

**Interfaces:**
- Produces: `object ClaudeStatBundle { fun message(key: String, vararg params: Any): String }` (DynamicBundle, `@PropertyKey(resourceBundle = "messages.ClaudeStatBundle")`).

- [ ] **Step 1: Write `BundleParityTest.testSameKeys`** — loads both `.properties` files from the classpath with `java.util.Properties`, asserts `en.keys == uk.keys` and that the set is non-empty (seed both files with `plugin.name=Context & Limits for Claude Code`).
- [ ] **Step 2: Do the renames/deletions above and create the bundle.**
- [ ] **Step 3: Run** `./gradlew test buildPlugin` — Expected: BUILD SUCCESSFUL, `BundleParityTest` passes, `build/distributions/claude-stat-0.1.0.zip` exists.
- [ ] **Step 4: Commit** `chore: rename template to Context & Limits for Claude Code`.

### Task 2: Verify how Claude Code runs statusLine on Windows

Research task; decides whether Task 6 also needs `bridge.ps1`.

**Files:**
- Modify: `docs/superpowers/specs/2026-12-07-claude-usage-widget-design.md` §5.1 (replace the "ризик" paragraph with the finding and its source link)

- [ ] **Step 1:** Read https://code.claude.com/docs/en/statusline and the Windows setup/settings docs; determine which shell executes `statusLine.command` on native Windows (Git Bash vs cmd/PowerShell) and how a path with spaces must be quoted.
- [ ] **Step 2:** Record the result in the spec with the URL. If it is **not** Git Bash, append to this plan a Task 6b mirroring Task 6 for `bridge.ps1` (same behaviour, same tests on the Windows runner) and change Task 7's command builder to emit `powershell -NoProfile -ExecutionPolicy Bypass -File "<path>"` on Windows.
- [ ] **Step 3: Commit** `docs: record Windows statusLine shell finding`.

### Task 3: Snapshot model and parser

**Files:**
- Create: `src/main/kotlin/io/github/valeriisynenko/claudestat/data/SessionSnapshot.kt`
- Create: `src/main/kotlin/io/github/valeriisynenko/claudestat/data/SnapshotParser.kt`
- Test: `src/test/kotlin/io/github/valeriisynenko/claudestat/data/SnapshotParserTest.kt`, fixtures in `src/test/resources/statusline/` (`full.json` = the spike dump shape from spec §3, `start-null.json` with `used_percentage: null` and no `rate_limits`, `float.json` with `used_percentage: 7.5`, `one-window.json` with only `seven_day`, `broken.json` = truncated text)

**Interfaces:**
- Produces:
  ```kotlin
  data class LimitWindow(val usedPercent: Int, val resetsAt: Instant)
  data class SessionSnapshot(
      val sessionId: String, val sessionName: String?, val projectDir: String?, val cwd: String?,
      val modelName: String?, val contextPercent: Int?, val contextWindowSize: Long?, val contextTokens: Long?,
      val fiveHour: LimitWindow?, val sevenDay: LimitWindow?, val updatedAt: Instant,
  )
  object SnapshotParser { fun parse(json: String, updatedAt: Instant): SessionSnapshot? }
  ```
  `projectDir` = `workspace.project_dir`, `cwd` = `workspace.current_dir` ?: `cwd`. `contextTokens` = sum of `current_usage.input_tokens + cache_creation_input_tokens + cache_read_input_tokens` (null if `current_usage` absent). Percentages round half-up to Int. `resetsAt` from unix seconds.

- [ ] **Step 1: Write tests:** `full` → `contextPercent==7`, `contextWindowSize==1_000_000`, `contextTokens==73423` (4+1955+71464), `fiveHour==LimitWindow(7, Instant.ofEpochSecond(1796686800))`, `sessionName=="JetBrains-плагін статус-бару Claude"`; `start-null` → `contextPercent==null`, both windows null; `float` → `8`; `one-window` → `fiveHour==null`, `sevenDay!=null`; `broken` → `null`; JSON without `session_id` → `null`; unknown extra fields ignored.
- [ ] **Step 2: Run** `./gradlew test --tests '*SnapshotParserTest'` — Expected: FAIL (unresolved reference).
- [ ] **Step 3: Implement** with Gson `JsonParser.parseString`; catch `JsonParseException`/`IllegalStateException` → `null`.
- [ ] **Step 4: Run** — Expected: PASS.
- [ ] **Step 5: Commit** `feat: parse Claude Code statusLine JSON`.

### Task 4: Pure logic — severity, staleness, session selection, limits

**Files:**
- Create: `src/main/kotlin/io/github/valeriisynenko/claudestat/logic/Severity.kt`
- Create: `src/main/kotlin/io/github/valeriisynenko/claudestat/logic/SessionSelector.kt`
- Create: `src/main/kotlin/io/github/valeriisynenko/claudestat/logic/LimitsResolver.kt`
- Test: `src/test/kotlin/io/github/valeriisynenko/claudestat/logic/{SeverityTest,SessionSelectorTest,LimitsResolverTest}.kt`

**Interfaces:**
- Consumes: `SessionSnapshot`, `LimitWindow` (Task 3).
- Produces:
  ```kotlin
  enum class Severity { NORMAL, WARNING, CRITICAL }
  data class Thresholds(val warn: Int, val critical: Int)
  fun severityOf(percent: Int?, t: Thresholds): Severity          // null → NORMAL
  val STALE_AFTER: Duration = Duration.ofMinutes(30)
  val OTHER_SESSION_WINDOW: Duration = Duration.ofHours(24)
  fun isStale(updatedAt: Instant, now: Instant): Boolean
  fun formatAge(d: Duration): String                               // "5m", "2h", "3d" (largest unit, floor)

  object SessionSelector {
      fun belongsTo(s: SessionSnapshot, projectRoot: Path): Boolean
      fun select(all: Collection<SessionSnapshot>, projectRoot: Path, preferredSessionId: String?): SessionSnapshot?
      fun othersOverThreshold(all: Collection<SessionSnapshot>, projectRoot: Path, current: SessionSnapshot?, warn: Int, now: Instant): List<SessionSnapshot>
      fun othersInProject(all: Collection<SessionSnapshot>, projectRoot: Path, current: SessionSnapshot?): List<SessionSnapshot> // newest first
  }
  data class Limits(val fiveHour: LimitWindow?, val sevenDay: LimitWindow?, val updatedAt: Instant?)
  object LimitsResolver { fun resolve(all: Collection<SessionSnapshot>, now: Instant): Limits }
  ```
  `belongsTo`: normalize both paths (`toAbsolutePath().normalize()`, then `toRealPath()` when it exists, fallback to normalized) and check `startsWith(root)` for `projectDir` or `cwd`. `select`: preferred id if present **and** it belongs to the project, else newest `updatedAt` among project sessions, else null. `resolve`: newest snapshot having at least one window; drop windows with `resetsAt <= now`.

- [ ] **Step 1: Write tests:** severity boundaries 69/70/84/85 → NORMAL/WARNING/WARNING/CRITICAL with `Thresholds(70,85)`; `isStale` at 29m59s false, 30m true; `formatAge(Duration.ofMinutes(125)) == "2h"`; `select` prefers preferred id, ignores preferred id from another project, falls back to newest, returns null for empty; `belongsTo` true for trailing-slash root, for a subdirectory `cwd`, and for a symlinked root (create a temp dir + `Files.createSymbolicLink`, skip via `Assume` on Windows); `othersOverThreshold` excludes current, excludes 25-hour-old, includes 70%; `resolve` picks newest with windows, drops a window whose `resetsAt` is 1 s in the past, returns all-null `Limits` for empty input.
- [ ] **Step 2: Run** `./gradlew test --tests '*.logic.*'` — Expected: FAIL.
- [ ] **Step 3: Implement.**
- [ ] **Step 4: Run** — Expected: PASS.
- [ ] **Step 5: Commit** `feat: session selection, limits and severity rules`.

### Task 5: Session store (polling, cleanup)

**Files:**
- Create: `src/main/kotlin/io/github/valeriisynenko/claudestat/data/ClaudePaths.kt`
- Create: `src/main/kotlin/io/github/valeriisynenko/claudestat/data/SessionDirScanner.kt`
- Create: `src/main/kotlin/io/github/valeriisynenko/claudestat/data/SessionStore.kt`
- Modify: `plugin.xml` (`<applicationService serviceImplementation="…data.SessionStore"/>`)
- Test: `src/test/kotlin/io/github/valeriisynenko/claudestat/data/{ClaudePathsTest,SessionDirScannerTest}.kt`

**Interfaces:**
- Consumes: `SnapshotParser.parse` (Task 3).
- Produces:
  ```kotlin
  class ClaudePaths(env: Map<String, String> = System.getenv(), home: Path = Path.of(System.getProperty("user.home"))) {
      val claudeDir: Path; val settingsFile: Path; val dataDir: Path
      val sessionsDir: Path; val bridgeDir: Path; val bridgeScript: Path          // bridgeDir/bridge.sh
      val originalStatusLineFile: Path; val originalCommandFile: Path             // dataDir/original-statusline.json, dataDir/original-command.txt
  }
  class SessionDirScanner(private val dir: Path, private val maxAge: Duration = Duration.ofDays(7)) {
      /** Returns the full current map; keeps the previous snapshot when a file fails to parse; deletes files older than maxAge. */
      fun scan(previous: Map<String, SessionSnapshot>, now: Instant): Map<String, SessionSnapshot>
  }
  @Service(Service.Level.APP) class SessionStore(cs: CoroutineScope) {
      val snapshots: StateFlow<Map<String, SessionSnapshot>>
  }
  ```
  Scanner re-parses only files whose mtime differs from the snapshot's `updatedAt`; ignores `*.tmp`; missing dir → empty map. `SessionStore` runs `scan` every 2 s on `Dispatchers.IO` in the service coroutine scope.

- [ ] **Step 1: Write tests:** `ClaudePaths` with `CLAUDE_CONFIG_DIR=/x/y` → `settingsFile==/x/y/settings.json`, `dataDir==/x/y/claude-stat`; without it → `home/.claude/...`. Scanner: new file appears → in map; file overwritten with broken JSON → **previous snapshot kept** (Review Focus 1); file deleted → removed; `.tmp` ignored; file with mtime 8 days old → deleted from disk and absent; missing dir → empty.
- [ ] **Step 2: Run** `./gradlew test --tests '*.data.*'` — Expected: FAIL.
- [ ] **Step 3: Implement.**
- [ ] **Step 4: Run** — Expected: PASS.
- [ ] **Step 5: Commit** `feat: poll bridge session files`.

### Task 6: `bridge.sh`

**Files:**
- Create: `src/main/resources/bridge/bridge.sh`
- Test: `src/test/kotlin/io/github/valeriisynenko/claudestat/bridge/BridgeScriptTest.kt` (runs the script with `ProcessBuilder("sh", script)`; `Assume` that `sh` exists)

**Interfaces:**
- Produces: script layout contract — the script lives at `<data>/bridge/bridge.sh` and derives `<data>` from its own location; reads `<data>/original-command.txt` (raw command, may be absent/empty).

Script (exact; shell subtleties are the point):
```sh
#!/bin/sh
# Claude Code statusLine bridge, installed by "Context & Limits for Claude Code".
DATA_DIR=$(cd "$(dirname "$0")/.." && pwd)
input=$(cat)
sid=$(printf '%s\n' "$input" | sed -n 's/.*"session_id"[[:space:]]*:[[:space:]]*"\([A-Za-z0-9_-]*\)".*/\1/p' | head -n 1)
if [ -n "$sid" ]; then
  mkdir -p "$DATA_DIR/sessions" 2>/dev/null \
    && printf '%s' "$input" > "$DATA_DIR/sessions/$sid.json.tmp" 2>/dev/null \
    && mv -f "$DATA_DIR/sessions/$sid.json.tmp" "$DATA_DIR/sessions/$sid.json" 2>/dev/null
fi
if [ -s "$DATA_DIR/original-command.txt" ]; then
  printf '%s' "$input" | sh -c "$(cat "$DATA_DIR/original-command.txt")"
fi
exit 0
```

- [ ] **Step 1: Write tests** (temp `<data>` with the script copied to `bridge/`): stdin with `session_id:"abc-1"` → `sessions/abc-1.json` equals stdin; no original → stdout empty, exit 0; original `cat | wc -c | tr -d ' '` → stdout equals stdin byte length (proves same stdin incl. Cyrillic `session_name`, Review Focus 3); original `echo "a|b" && printf '%s' 'q"uote'` → stdout `a|b\nq"uote`; original `exit 3` → exit code 0; `session_id:"../evil"` → no file written anywhere, original still runs; sessions dir not writable (chmod 500) → original output still printed.
- [ ] **Step 2: Run** `./gradlew test --tests '*BridgeScriptTest'` — Expected: FAIL (script missing).
- [ ] **Step 3: Add the script.**
- [ ] **Step 4: Run** — Expected: PASS.
- [ ] **Step 5: Commit** `feat: statusLine bridge script`.

### Task 6b: `bridge.ps1` (Windows)

Added by Task 2 finding: on native Windows Claude Code runs `statusLine.command` via Git Bash if installed, otherwise PowerShell (https://code.claude.com/docs/en/statusline#windows-configuration), so a POSIX-only bridge is not enough.

**Files:**
- Create: `src/main/resources/bridge/bridge.ps1`
- Test: `src/test/kotlin/io/github/valeriisynenko/claudestat/bridge/BridgePs1ScriptTest.kt` (runs `powershell -NoProfile -ExecutionPolicy Bypass -File <script>`; `Assume` Windows OS, runs on the Windows CI runner)

**Interfaces:**
- Produces: same layout contract as Task 6 — script at `<data>/bridge/bridge.ps1`, derives `<data>` from `$PSScriptRoot`; reads `<data>/original-command.txt`.

Behaviour identical to `bridge.sh`: read all stdin (UTF-8, byte-exact); extract `session_id` by regex `[A-Za-z0-9_-]+` only; write `sessions/<id>.json.tmp` then atomic rename; run the original command with the same stdin and print its stdout; always exit 0. The original command is run with the shell Claude Code would have used: `bash -c` if Git Bash is found, otherwise `powershell -NoProfile -Command`.
Git Bash resolution order (never plain `bash.exe` from PATH, which may be the WSL launcher): (1) `CLAUDE_CODE_GIT_BASH_PATH`; (2) `bin\bash.exe` derived from `git.exe` on PATH; (3) default `Program Files\Git` locations (`bin\bash.exe`). Any candidate under `System32` or `WindowsApps` is rejected. Nothing found, or detection ambiguous/failing → PowerShell (matches Claude Code's documented behaviour: PowerShell when Git Bash is absent). Any failure to start or run the original is swallowed: exit code 0, any output already produced is still printed.
Encoding: Windows PowerShell 5.1 defaults to the OEM/ANSI code page, so read stdin as raw bytes (or set `[Console]::InputEncoding`/`OutputEncoding` to UTF-8 without BOM) so Cyrillic `session_name` is byte-exact in both the saved session file and the forwarded stdin.

- [ ] **Step 1: Write tests** mirroring Task 6 (same cases, incl. Cyrillic `session_name` byte-exactness, `../evil` session id, unwritable sessions dir, original `exit 3` → exit 0), plus: a space in the data dir path; a fake `System32\\bash.exe` / `WindowsApps` candidate is rejected (falls back to PowerShell, never runs WSL); `CLAUDE_CODE_GIT_BASH_PATH` takes precedence; failure to launch the original → exit 0.
- [ ] **Step 1b: Benchmark** on the Windows CI runner: measure bridge overhead (bridge.ps1 with empty original vs. a no-op `powershell -NoProfile -Command exit`) over 10 runs each; median overhead must be < 300 ms. PowerShell startup cost is accepted (no reliable lighter cross-shell path); the test fails if the budget is exceeded.
- [ ] **Step 2: Run** `./gradlew test --tests '*BridgePs1ScriptTest'` on the Windows runner — Expected: FAIL.
- [ ] **Step 3: Add the script.**
- [ ] **Step 4: Run** — Expected: PASS.
- [ ] **Step 5: Commit** `feat: Windows statusLine bridge script`.

**Change for Task 7:** `bridgeCommand` emits `sh "<abs path>/bridge.sh"` on macOS/Linux and, on Windows, `powershell -NoProfile -ExecutionPolicy Bypass -File "<abs path with forward slashes>/bridge.ps1"`. Installer copies `bridge.ps1` on Windows. Add tests for the Windows form with a path containing a space (`C:/Users/John Doe/.claude/claude-stat/bridge/bridge.ps1`), and a Windows-runner test that runs the generated command through both Git Bash (`bash -c "<command>"`) and PowerShell, asserting the session file appears in both.

### Task 7: Connect / disconnect (settings.json patcher + installer)

**Files:**
- Create: `src/main/kotlin/io/github/valeriisynenko/claudestat/bridge/SettingsJsonPatcher.kt`
- Create: `src/main/kotlin/io/github/valeriisynenko/claudestat/bridge/BridgeInstaller.kt`
- Test: `src/test/kotlin/io/github/valeriisynenko/claudestat/bridge/{SettingsJsonPatcherTest,BridgeInstallerTest}.kt`

**Interfaces:**
- Consumes: `ClaudePaths` (Task 5), `bridge/bridge.sh` resource (Task 6), `bridge/bridge.ps1` resource (Task 6b).
- Produces:
  ```kotlin
  enum class BridgeStatus { NOT_CONNECTED, CONNECTED, REPLACED_EXTERNALLY }
  object SettingsJsonPatcher {
      class InvalidSettings(cause: Throwable) : Exception(cause)
      fun statusLineOf(settingsJson: String?): JsonObject?                       // throws InvalidSettings
      fun withStatusLine(settingsJson: String?, statusLine: JsonObject?): String // null → key removed; other keys and order kept
  }
  fun bridgeCommand(script: Path): String                                      // `sh "<absolute path>"`, `"` and `\` escaped
  class BridgeInstaller(private val paths: ClaudePaths) {
      fun status(): BridgeStatus
      fun connect()      // copy script (chmod +x), backup settings.json → settings.json.claude-stat.bak, save original statusLine (json + command txt) if it is not ours, write ours keeping original's other fields (e.g. padding)
      fun disconnect()   // restore original statusLine (or remove key), delete original-* files
  }
  ```
  `status()`: CONNECTED if `statusLine.command == bridgeCommand(paths.bridgeScript)`; REPLACED_EXTERNALLY if `originalStatusLineFile` exists but the command differs; else NOT_CONNECTED. Writes are atomic (`.tmp` + `Files.move(ATOMIC_MOVE, REPLACE_EXISTING)`); missing `claudeDir`/`settings.json` are created. Gson with `setPrettyPrinting().disableHtmlEscaping()`.

- [ ] **Step 1: Write tests:** patcher keeps unrelated keys and their order; removes key with `null`; throws `InvalidSettings` on `{broken`; `bridgeCommand(Path.of("/Users/John Doe/.claude/claude-stat/bridge/bridge.sh"))` → `sh "/Users/John Doe/.claude/claude-stat/bridge/bridge.sh"` (Review Focus 2). Installer (temp home): no settings file → connect creates it with our statusLine, no original files; existing `{"statusLine":{"type":"command","command":"ccstatusline","padding":0},"model":"opus"}` → after connect: backup exists and equals the old file, `original-command.txt == "ccstatusline"`, new statusLine has our command and `padding:0`, `model` kept; connect twice → original still `ccstatusline` (not ours); disconnect → file content equals the pre-connect JSON semantically; `status()` → NOT_CONNECTED / CONNECTED / REPLACED_EXTERNALLY (after manually setting another command); invalid settings → `connect()` throws `InvalidSettings` and the file is unchanged; end-to-end: after connect, run the configured command through `sh -c` with a sample stdin from a home path containing a space → session file appears (Review Focus 2).
- [ ] **Step 2: Run** `./gradlew test --tests '*.bridge.*'` — Expected: FAIL.
- [ ] **Step 3: Implement.**
- [ ] **Step 4: Run** — Expected: PASS.
- [ ] **Step 5: Commit** `feat: connect and disconnect the statusLine bridge`.

### Task 8: Onboarding, reconnect, project override hint, uninstall

**Files:**
- Create: `src/main/kotlin/io/github/valeriisynenko/claudestat/bridge/ProjectOverrideDetector.kt`
- Create: `src/main/kotlin/io/github/valeriisynenko/claudestat/bridge/OnboardingActivity.kt`
- Create: `src/main/kotlin/io/github/valeriisynenko/claudestat/bridge/UninstallListener.kt`
- Create: `src/main/kotlin/io/github/valeriisynenko/claudestat/settings/ClaudeStatSettings.kt`
- Modify: `plugin.xml` (`postStartupActivity`, `applicationListeners` for `com.intellij.ide.plugins.DynamicPluginListener`, `applicationService` for settings), both bundles
- Test: `src/test/kotlin/io/github/valeriisynenko/claudestat/bridge/ProjectOverrideDetectorTest.kt`

**Interfaces:**
- Consumes: `BridgeInstaller`, `BridgeStatus` (Task 7), `Thresholds` (Task 4).
- Produces:
  ```kotlin
  object ProjectOverrideDetector {
      fun managedSettingsFiles(osName: String = System.getProperty("os.name")): List<Path>
      // macOS: /Library/Application Support/ClaudeCode/managed-settings.json; Linux: /etc/claude-code/managed-settings.json; Windows: C:\ProgramData\ClaudeCode\managed-settings.json
      fun overrides(projectRoot: Path, managed: List<Path> = managedSettingsFiles()): Boolean
      // true if <root>/.claude/settings.json, <root>/.claude/settings.local.json or any managed file has a "statusLine" key; unreadable/invalid files → ignored
  }
  @State(name = "ClaudeStatSettings", storages = [Storage("claudeStat.xml")])
  @Service(Service.Level.APP) class ClaudeStatSettings : SimplePersistentStateComponent<ClaudeStatSettings.State>(State()) {
      class State : BaseState() { var ctxWarn by property(70); var ctxCritical by property(85); var limWarn by property(75); var limCritical by property(90); var onboardingDismissed by property(false) }
      val contextThresholds: Thresholds; val limitThresholds: Thresholds
  }
  ```
  `OnboardingActivity` (ProjectActivity): NOT_CONNECTED and not dismissed → balloon "Connect Claude Code?" with actions Connect / Don't ask again; REPLACED_EXTERNALLY → "Claude Code is no longer connected. Reconnect?" (reconnect = `connect()`, which saves the current command as the new original). `InvalidSettings` → error balloon, nothing written. Show at most once per IDE session (app-level flag). `UninstallListener.beforePluginUnload(descriptor, isUpdate)`: if it is our plugin id and `!isUpdate` → `disconnect()`, swallow and log exceptions.

- [ ] **Step 1: Write tests** for `ProjectOverrideDetector`: no `.claude` → false; `settings.local.json` with `statusLine` → true; `settings.json` without it → false; invalid JSON → false; a temp "managed" file with `statusLine` → true; `managedSettingsFiles("Mac OS X")` returns the macOS path.
- [ ] **Step 2: Run** `./gradlew test --tests '*ProjectOverrideDetectorTest'` — Expected: FAIL.
- [ ] **Step 3: Implement detector, settings, activity, listener; add bundle keys (en + uk).**
- [ ] **Step 4: Run** `./gradlew test` — Expected: PASS (including `BundleParityTest`).
- [ ] **Step 5: Commit** `feat: onboarding, reconnect and uninstall cleanup`.

### Task 9: Air tab → session id

**Files:**
- Create: `src/main/kotlin/io/github/valeriisynenko/claudestat/air/AirSessionResolver.kt`
- Create: `src/main/kotlin/io/github/valeriisynenko/claudestat/air/AirIdentities.kt`
- Test: `src/test/kotlin/io/github/valeriisynenko/claudestat/air/{AirSessionResolverTest,AirIdentitiesTest}.kt` (fake classes with fields `sessionId: String` and `localSessionIdentities: MutableStateFlow<FakeIdentity>`, where `FakeIdentity.localSessionId` `toString()`s as `local:…`)

**Interfaces:**
- Produces:
  ```kotlin
  const val AIR_TAB_FILE_CLASS = "com.intellij.air.thread.view.AgentThreadViewVirtualFile"
  object AirSessionResolver {
      fun isAirTab(file: Any?): Boolean                                       // class name match, walking superclasses
      fun candidateIds(file: Any): List<String>                               // [sessionId field, then identities lookup of localSessionId] — never throws
      fun resolve(file: Any?, knownSessionIds: Set<String>, lookup: (String) -> String? = AirIdentities::lookup): String?
  }
  object AirIdentities {
      fun lookup(localSessionId: String, configDir: Path = PathManager.getConfigDir()): String?
      // scans configDir/air/session-identities/*/session-identities.json: registrations[].localSessionId → currentAgentIdentity.sessionId
  }
  ```
  `resolve` returns the first candidate contained in `knownSessionIds`, else null. Reflection: find declared field by name up the hierarchy, `isAccessible = true`; for `localSessionIdentities` read the field, call `getValue()` if present (StateFlow), then field/getter `localSessionId`, `toString()`. Every exception (incl. `InaccessibleObjectException`, `LinkageError`) → skip that candidate; log once at debug.

- [ ] **Step 1: Write tests:** fake with known `sessionId` → that id; fake with draft `sessionId` not known + `localSessionId` that the lookup maps to a known id → the mapped id; fake without fields → null; field getter throwing → null (no exception); `isAirTab` false for a `String`; `AirIdentities.lookup` on a temp config dir with the JSON from spec §3 → `516256cc-96b2-437c-ab89-b61e16dd1901` for `local:d4e3bdf7-b594-466a-89ee-e8d1befcc0ef`, null for unknown, null for broken file.
- [ ] **Step 2: Run** `./gradlew test --tests '*.air.*'` — Expected: FAIL.
- [ ] **Step 3: Implement.**
- [ ] **Step 4: Run** — Expected: PASS.
- [ ] **Step 5: Commit** `feat: resolve Claude session from selected Air tab`.

### Task 10: Status bar widgets

**Files:**
- Create: `src/main/kotlin/io/github/valeriisynenko/claudestat/ui/ProjectSessionTracker.kt`
- Create: `src/main/kotlin/io/github/valeriisynenko/claudestat/ui/WidgetText.kt`
- Create: `src/main/kotlin/io/github/valeriisynenko/claudestat/ui/ContextWidget.kt` (+ `ContextWidgetFactory`)
- Create: `src/main/kotlin/io/github/valeriisynenko/claudestat/ui/LimitsWidget.kt` (+ `LimitsWidgetFactory`)
- Modify: `plugin.xml` (`statusBarWidgetFactory` ×2, ids `ClaudeStat.Context`, `ClaudeStat.Limits`, `order` next to background progress; `projectService` tracker), both bundles
- Test: `src/test/kotlin/io/github/valeriisynenko/claudestat/ui/WidgetTextTest.kt`, `src/test/kotlin/io/github/valeriisynenko/claudestat/ui/WidgetFactoriesTest.kt` (`BasePlatformTestCase`)

**Interfaces:**
- Consumes: `SessionStore.snapshots` (5), `SessionSelector`, `LimitsResolver`, `severityOf`, `isStale`, `formatAge` (4), `AirSessionResolver.resolve` (9), `BridgeInstaller.status` (7), `ProjectOverrideDetector.overrides` (8), `ClaudeStatSettings` (8).
- Produces:
  ```kotlin
  data class ContextView(val text: String, val percent: Int?, val severity: Severity, val stale: Boolean, val warnOthers: Boolean, val tooltipHtml: String, val notConnected: Boolean)
  data class LimitsView(val parts: List<Pair<String, Severity>>, val stale: Boolean, val tooltipHtml: String)   // e.g. [("5h 31%", NORMAL), ("7d 18%", NORMAL)]; empty → widget shows "—"
  object WidgetText {
      fun context(current: SessionSnapshot?, others: List<SessionSnapshot>, othersOver: List<SessionSnapshot>, t: Thresholds, now: Instant, bridge: BridgeStatus, overridden: Boolean): ContextView
      fun limits(l: Limits, t: Thresholds, now: Instant): LimitsView
      fun tokens(n: Long): String                 // 880000 → "880k", 1000000 → "1M"
      fun resetsIn(d: Duration): String           // bundle-formatted "1h 12m" / "4d"
  }
  @Service(Service.Level.PROJECT) class ProjectSessionTracker(project: Project, cs: CoroutineScope) {
      val context: StateFlow<ContextView>; val limits: StateFlow<LimitsView>
  }
  ```
  Text per spec §5.6: `ctx 42%` (bar drawn by the widget), `ctx —` when percent null, stale → age suffix `·2h`, not connected → `ctx ⚙` with click running `BridgeInstaller.connect()`. Tooltips per spec §5.6 (headline `sessionName · model · window`, percent with tokens, updated-ago, other sessions list with ⚠ marks; limits with reset countdown); override hint line when `overridden`. Tracker recomputes on `SessionStore.snapshots` change, on `FileEditorManagerListener.selectionChanged`, and every 60 s; preferred session id = `AirSessionResolver.resolve(selectedFile, snapshots.keys)` re-evaluated on every recompute. Widget component: `CustomStatusBarWidget` with a small `JComponent` painting the bar (width ~44 px, colors: NORMAL `JBColor` blue, WARNING yellow, CRITICAL red; stale → gray italic text).

- [ ] **Step 1: Write `WidgetTextTest`:** 42% normal → text `ctx 42%`, severity NORMAL; 88% with an over-threshold other → CRITICAL + `warnOthers`; null percent → `ctx —`; updated 2 h ago → `stale` and text ends with `·2h`; `NOT_CONNECTED` → `notConnected` and text `ctx ⚙`; limits 94/18 with `Thresholds(75,90)` → `[("5h 94%", CRITICAL), ("7d 18%", NORMAL)]`; limits empty → `parts` empty; `tokens(880_000)=="880k"`; `resetsIn(Duration.ofMinutes(72))=="1h 12m"`; tooltip contains the other session's name and `91%`; overridden → tooltip contains the override hint text from the bundle.
- [ ] **Step 2: Write `WidgetFactoriesTest`:** both factories are registered (`StatusBarWidgetFactory.EP_NAME.extensionList` contains ids `ClaudeStat.Context`, `ClaudeStat.Limits`) and `isAvailable(project)` is true.
- [ ] **Step 3: Run** `./gradlew test --tests '*.ui.*'` — Expected: FAIL.
- [ ] **Step 4: Implement.**
- [ ] **Step 5: Run** `./gradlew test` — Expected: PASS.
- [ ] **Step 6: Manual check:** `./gradlew runIde` against the local IDE (temporarily `local("/Users/valeriisynenko/Applications/IntelliJ IDEA.app")` in `build.gradle.kts`, not committed), connect via the balloon, open two Air sessions, switch tabs → context widget follows; open a file → shows newest; limits shown. Note results in the commit message body.
- [ ] **Step 7: Commit** `feat: context and limits status bar widgets`.

### Task 11: Settings page

**Files:**
- Create: `src/main/kotlin/io/github/valeriisynenko/claudestat/settings/ClaudeStatConfigurable.kt`
- Modify: `plugin.xml` (`applicationConfigurable parentId="tools" id="ClaudeStat" key="settings.title"`), both bundles
- Test: `src/test/kotlin/io/github/valeriisynenko/claudestat/settings/ClaudeStatConfigurableTest.kt` (`BasePlatformTestCase`)

**Interfaces:**
- Consumes: `ClaudeStatSettings` (8), `BridgeInstaller` (7).
- Produces: settings UI (Kotlin UI DSL `panel {}`): four int fields 1..100 with validation `warn < critical`, a status label (`BridgeStatus`) and Connect/Disconnect button.

- [ ] **Step 1: Write test:** create configurable, set ctx warn 60 / critical 80 via the bound state, `apply()` → `ClaudeStatSettings.contextThresholds == Thresholds(60, 80)`; `warn >= critical` → `apply()` throws `ConfigurationException`.
- [ ] **Step 2: Run** `./gradlew test --tests '*ClaudeStatConfigurableTest'` — Expected: FAIL.
- [ ] **Step 3: Implement.**
- [ ] **Step 4: Run** `./gradlew test` — Expected: PASS.
- [ ] **Step 5: Commit** `feat: settings page with thresholds and bridge control`.

### Task 12: CI matrix, Plugin Verifier, README

**Files:**
- Modify: `.github/workflows/build.yml` (the `test` job runs on `matrix.os: [ubuntu-latest, macos-latest, windows-latest]`; on Windows run tests from Git Bash shell `shell: bash`)
- Modify: `build.gradle.kts` (`intellijPlatform { pluginVerification { ides { recommended() } } }` if not already provided by the template; `pluginConfiguration.ideaVersion.sinceBuild` = lowest build where all used APIs exist, found by running `verifyPlugin`)
- Modify: `README.md` (what it shows, how connect works, manual disconnect: restore `statusLine` from `~/.claude/settings.json.claude-stat.bak` or use Settings → Tools → Context & Limits → Disconnect)

- [ ] **Step 1: Run** `./gradlew verifyPlugin` locally — Expected: no compatibility problems; adjust `sinceBuild` until it passes.
- [ ] **Step 2: Push the branch** (ask the user first) and confirm the build workflow is green on all three OSes.
- [ ] **Step 3: Commit** `ci: test on macOS, Linux and Windows; verify plugin`.
