<!-- Keep a Changelog guide -> https://keepachangelog.com -->

# Stat Claude Changelog

## [Unreleased]

## [0.2.0] - 2026-12-22

### Added

- A session running in a renamed Terminal tab (tab menu → Rename Session) is shown under the tab's name. Works with the new Terminal on macOS and Linux.

### Fixed

- The connection script is updated automatically when the plugin updates, so already connected users get new features without reconnecting.

## [0.1.0] - 2026-12-20

### Added

- Status bar indicators for Claude Code: context window usage (ctx), 5-hour and 7-day usage limits — each with its own bar and each can be hidden separately.
- Bar colour blends smoothly from green through yellow and orange to red; configurable colour points.
- Table tooltips with the session name, tokens, model and time until reset.
- One-click connection to Claude Code that keeps any existing status line working.
- Subagents section in the Context Window details: each subagent of the session by name; click one to see its model, tokens, estimated cost, time, type, rights, tools used and status.
- Indicator style option: show each indicator as a horizontal bar or as a small ring.

[Unreleased]: https://github.com/Valerii-Synenko/claude-stat/compare/v0.2.0...HEAD
[0.2.0]: https://github.com/Valerii-Synenko/claude-stat/compare/v0.1.0...v0.2.0
[0.1.0]: https://github.com/Valerii-Synenko/claude-stat/commits/v0.1.0
