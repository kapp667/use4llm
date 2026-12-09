#!/usr/bin/env bash
# Phase E, unit E3, part 1: tlaops never ends with no spec and no message. Each run below must
# either write UseOps.tla and say "written to", or write no spec and print a message that is
# more than a bare file name (the bug: a model given on USE's command line by a path from
# another folder printed only "tlaops: incby.use" and wrote nothing).
# Usage: analysis/phase-e/no-silence.sh <USE home with use2tla.jar> <out dir>
set -euo pipefail
here="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
use="$(cd "${1:?USE home}" && pwd)"; out="${2:?out dir}"
rm -rf "$out"; mkdir -p "$out/m"; out="$(cd "$out" && pwd)"
cp "$here/../phase-d/incby.use" "$out/m/"
printf 'calls Register::incBy 1\n' >"$out/m/min.settings"
run() { # <name> <folder USE starts in> <model path from there> <tlaops arguments> <expect: spec | refusal>
  local n="$1"; printf 'tlaops %s\nexit\n' "$4" >"$out/$n.cmd"
  local r; r="$(cd "$2" && timeout 120 java -Djava.awt.headless=true -jar "$use/lib/use-gui.jar" -nogui -nr "$3" "$out/$n.cmd" </dev/null 2>&1 | grep 'tlaops:' | sed "s|$out/||g" || true)"
  echo "  $n: ${r:-<nothing>}"
  local msg="${r#tlaops: }"
  case "$5" in
    spec) [ -f "$out/$n/UseOps.tla" ] && grep -q 'written to' <<<"$r" || { echo "  $n: FAILED, expected a spec"; exit 1; } ;;
    refusal) [ ! -f "$out/$n/UseOps.tla" ] && [ -n "$r" ] && grep -q ' ' <<<"$msg" || { echo "  $n: FAILED, expected a refusal with a message"; exit 1; } ;;
  esac
}
run from-model-folder "$out/m" incby.use "$out/m/min.settings $out/from-model-folder" spec
run from-other-folder "$out" m/incby.use "$out/m/min.settings $out/from-other-folder" spec
run absolute-model "$out" "$out/m/incby.use" "$out/m/min.settings $out/absolute-model" spec
run missing-settings "$out/m" incby.use "no-such.settings $out/missing-settings" refusal
run model-as-settings "$out/m" incby.use "incby.use min.settings $out/model-as-settings" refusal
echo "no silent run: 5 of 5"
