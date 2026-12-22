#!/bin/sh
# Claude Code statusLine bridge, installed by "Stat Claude".
# Nested call (the original command runs this bridge again): do nothing, never recurse.
if [ "${CLAUDE_STAT_BRIDGE:-}" = "1" ]; then
  exit 0
fi
DATA_DIR=$(cd "$(dirname "$0")/.." && pwd)
input=$(cat)
sid=$(printf '%s\n' "$input" | sed -n 's/.*"session_id"[[:space:]]*:[[:space:]]*"\([A-Za-z0-9_-]*\)".*/\1/p' | head -n 1)
if [ -n "$sid" ]; then
  # Record Claude's pid (our parent) so the IDE can match the session to the terminal tab running it.
  saved=$input
  rest=${input#"{"}
  if [ "$rest" != "$input" ]; then
    saved="{\"claude_stat_pid\":$PPID,$rest"
  fi
  mkdir -p "$DATA_DIR/sessions" 2>/dev/null \
    && printf '%s' "$saved" > "$DATA_DIR/sessions/$sid.json.tmp" 2>/dev/null \
    && mv -f "$DATA_DIR/sessions/$sid.json.tmp" "$DATA_DIR/sessions/$sid.json" 2>/dev/null
fi
if [ -s "$DATA_DIR/original-command.txt" ]; then
  CLAUDE_STAT_BRIDGE=1
  export CLAUDE_STAT_BRIDGE
  printf '%s' "$input" | sh -c "$(cat "$DATA_DIR/original-command.txt")"
fi
exit 0
