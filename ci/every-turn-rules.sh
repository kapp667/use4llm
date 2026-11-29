#!/usr/bin/env bash
# Write the "Rules on every turn" section of CLAUDE.md into a Claude Code rules file, which is
# loaded on every turn and after each compaction, also in a session that starts above the
# checkout. CLAUDE.md stays the only source: rerun this script after changing the section.
# Usage: ci/every-turn-rules.sh [<rules file>]   (default ~/.claude/rules/use-mode.md)
set -euo pipefail
here="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
out="${1:-$HOME/.claude/rules/use-mode.md}"
section="$(sed -n '/<!-- every-turn:start -->/,/<!-- every-turn:end -->/p' "$here/../CLAUDE.md" | sed '1d;$d')"
[ -n "$section" ] || { echo "every-turn-rules: no every-turn section in CLAUDE.md" >&2; exit 1; }
mkdir -p "$(dirname "$out")"
printf '%s\n\n%s\n' "<!-- Generated from CLAUDE.md of kapp667/use4llm-plugins by ci/every-turn-rules.sh. Do not edit. -->" "$section" > "$out"
echo "every-turn-rules: wrote $out"
