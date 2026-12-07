# Context & Limits for Claude Code

<!-- Plugin description -->
Shows how full the context window of your current Claude Code session is, plus your 5-hour and 7-day subscription limits, right in the IDE status bar. Colors change at configurable warning and critical thresholds (Settings | Tools | Context & Limits for Claude Code).

**How it connects.** With your consent, the plugin edits the `statusLine` entry in `~/.claude/settings.json` so that Claude Code pipes session data through a small bridge script installed in `~/.claude/claude-stat/`. It first backs up the file to `~/.claude/settings.json.claude-stat.bak`. If you already have a statusLine command, the bridge wraps it and keeps running it, so your existing status line keeps working.

**Disconnecting.** Settings | Tools | Context & Limits for Claude Code | Disconnect restores your original `statusLine`. The README on GitHub lists the manual steps.

**Privacy.** Data stays local: the plugin makes no network requests and needs no credentials or API keys.
<!-- Plugin description end -->

## What it shows

- **Context widget**: how full the context window of the current Claude Code session is. In JetBrains Air it follows the selected session tab.
- **Limits widget**: usage of the 5-hour and 7-day subscription limits.
- Colors change at configurable warning and critical thresholds (Settings | Tools | Context & Limits for Claude Code).

## How connecting works

Claude Code can pipe session data to a `statusLine` command. On first start the plugin offers to connect:

1. It installs a bridge script into `~/.claude/claude-stat/bridge/` (`bridge.sh`, or `bridge.ps1` on Windows, run with `powershell -NoProfile -ExecutionPolicy Bypass -File ...`).
2. It backs up `~/.claude/settings.json` to `~/.claude/settings.json.claude-stat.bak`.
3. It points `statusLine` in `~/.claude/settings.json` at the bridge. If you already had a statusLine command, the bridge wraps it and still runs it, so your existing status line keeps working.

The bridge writes the latest session data to a local file that the plugin reads.

## Privacy

Data stays local. The plugin makes no network requests and needs no credentials or API keys; it only reads what Claude Code itself passes to the bridge.

## Disconnecting

Use Settings | Tools | Context & Limits for Claude Code | Disconnect. This restores your original `statusLine`.

Uninstalling the plugin usually disconnects automatically. If the IDE needed a restart to uninstall it, or several IDEs share the same `~/.claude` data, the bridge may stay in place (it keeps running your original status line, so nothing breaks); use the manual steps below.

Manually: open `~/.claude/settings.json`, replace the `statusLine` entry with the one from `~/.claude/settings.json.claude-stat.bak` (or remove it if the backup had none), and delete `~/.claude/claude-stat/`.

## Known limitations

- A project-level `.claude/settings.json` or `.claude/settings.local.json` that defines `statusLine` overrides the user-level one, so the bridge is not called for that project and the widget shows no data (the widget tooltip says so). Add the bridge to that project's settings, or remove its `statusLine`.
- Windows: the bridge is run with `-ExecutionPolicy Bypass`. If a Group Policy enforces `AllSigned` (or similar), it overrides the flag and PowerShell refuses to run the unsigned bridge, so it cannot work. Disconnect to restore your original status line.

## Development

```
./gradlew test          # unit tests (Windows-only bridge.ps1 tests are skipped elsewhere)
./gradlew buildPlugin   # plugin ZIP in build/distributions
./gradlew verifyPlugin  # JetBrains Plugin Verifier
```

CI runs the tests on Linux, macOS and Windows.
