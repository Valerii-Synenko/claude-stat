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
