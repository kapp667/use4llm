#!/usr/bin/env bash
# The run-record checks of the prototype-to-production skill: its fixtures, then the records of the TLA+ plugin.
# Bazel runs it as //ci:run_records_test. The checks look for the repository root by its .git folder, so they run on
# a copy of the inputs with an empty one.
set -euo pipefail
# shellcheck source=/dev/null
[ -z "${JUNIT_TOOLS:-}" ] || . "$TEST_SRCDIR/_main/build/junit/tool_path.sh"
repo="$TEST_TMPDIR/repo"
mkdir -p "$repo/.git" "$repo/.claude" "$repo/p2p" "$repo/prototypes/use-to-tla"
cp -RL "$TEST_SRCDIR/_main/.claude/skills" "$repo/.claude/skills"
cp -RL "$TEST_SRCDIR/_main/p2p/tla-plugin" "$repo/p2p/tla-plugin"
cp -RL "$TEST_SRCDIR/_main/prototypes/use-to-tla/units" "$repo/prototypes/use-to-tla/units"
cd "$repo"
skill=.claude/skills/verify-prototype-to-production/scripts
bash "$skill/selftest.sh"
python3 -I "$skill/check-run.py" p2p/tla-plugin
