# Stat Claude

![Build](https://github.com/Valerii-Synenko/claude-stat/workflows/Build/badge.svg)
[![Version](https://img.shields.io/jetbrains/plugin/v/37544.svg)](https://plugins.jetbrains.com/plugin/37544-stat-claude)
[![Downloads](https://img.shields.io/jetbrains/plugin/d/37544.svg)](https://plugins.jetbrains.com/plugin/37544-stat-claude)

<!-- Plugin description -->
See how much of your Claude Code budget is left — right in the IDE status bar.

**What you get**

- **Context window usage** of your current Claude Code session — know before auto-compact kicks in.
- **5-hour and 7-day usage limits** of your Claude subscription, with time until reset.
- Bars change colour from green to red as you get closer to the limit.
- Works with Claude Code in the terminal and in JetBrains Air.

**Setup**

After installing, click **Connect** in the notification. That's it — numbers appear after Claude's next reply.

**What happens when you connect**

- The plugin adds a status line script to `~/.claude/settings.json`.
- A backup is saved first. If you already have a status line, it keeps working.
- To undo: **Settings → Tools → Stat Claude → Disconnect**.

**Privacy**

Everything stays on your computer. No network requests, no accounts, no tokens are read.

*Not affiliated with Anthropic. Usage limits require a Claude Pro or Max plan.*
<!-- Plugin description end -->

## What it shows

Three indicators, each with its own bar; hide any of them by right-clicking the status bar.

- **ctx** — how full the context window of the current Claude Code session is. In JetBrains Air it follows the selected session tab; the tooltip names the session.
- **5h** and **7d** — usage of the 5-hour and 7-day subscription limits.
- Bars blend from green through yellow and orange to red; the points are configurable in Settings → Tools → Stat Claude.

Click an indicator for details. The context popup shows the session, its tokens, model and cost, and lists the session's subagents:

![Context window popup](docs/images/ctx.png)

![Context window popup with subagents](docs/images/ctx_with_subagents.png)

The limit popups show how much is used and when the limit resets:

![5-hour limit popup](docs/images/5h.png)

![7-day limit popup](docs/images/7d.png)

Colour points and which indicators appear are set in Settings → Tools → Stat Claude:

![Settings](docs/images/settings.png)

## How connecting works

Claude Code can pipe session data to a `statusLine` command. On first start the plugin offers to connect:

1. It installs a bridge script into `~/.claude/claude-stat/bridge/` (`bridge.sh`, or `bridge.ps1` on Windows, run with `powershell -NoProfile -ExecutionPolicy Bypass -File ...`).
2. It backs up `~/.claude/settings.json` to `~/.claude/settings.json.claude-stat.bak`.
3. It points `statusLine` in `~/.claude/settings.json` at the bridge. If you already had a statusLine command, the bridge wraps it and still runs it, so your existing status line keeps working.

The bridge writes the latest session data to a local file that the plugin reads.

## Privacy

Data stays local. The plugin makes no network requests and needs no credentials or API keys; it only reads what Claude Code itself passes to the bridge.

## Disconnecting

Use Settings → Tools → Stat Claude | Disconnect. This restores your original `statusLine`.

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

## Credits

- Claude and Claude Code are products of [Anthropic](https://www.anthropic.com). All product names and marks belong to their owners; this plugin is not affiliated with or endorsed by Anthropic.

## License

[Apache License 2.0](LICENSE)

---
Plugin based on the [IntelliJ Platform Plugin Template](https://github.com/JetBrains/intellij-platform-plugin-template).
