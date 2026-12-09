#!/usr/bin/env bash
# Run ci/oracle/bounds.sh on each case of bounds-tests/cases and print PASS or FAIL per case, then
# ALL PASS or SOME FAIL as the last line. Exits 0 only if every case passes.
# Usage: ci/oracle/bounds-tests/run.sh [<case name>...]
#
# A case is a folder. Its kind is "check" unless it holds a file "kind".
#
# check: the script is given what it would receive in the oracle (flow F of the spec).
#   props               the properties file
#   m.out               USE output holding "info state" and "info model" (default: run.out)
#   run.out             USE output holding "info state" and the answers of the queries
#   expected.rc         the exit status of "bounds.sh check props run.out m.out"
#   expected.stdout     its exact stdout, or
#   expected.contains   lines its stdout must hold
#   must-query          optional; lines "bounds.sh queries props m.out" must print
#   The saved USE outputs come from USE 7.5.0 with the validator, run with the queries listed in
#   must-query (the count keys need none).
# oracle: ci/oracle/run.sh on a one-model corpus, with fake/java in place of USE.
#   fake-b-max          B_max the fake validator writes into the default properties file
#   expected.rc         the exit status of run.sh
#   expected.default-row, expected.wide-row
#                       "<check column><TAB><note column>" of that row of oracle.tsv
#   expected.bounds-file  optional; the exact content of default.bounds.txt in the case folder
set -uo pipefail

here="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
bounds="$here/../bounds.sh"
oraclerun="$here/../run.sh"
scratch="$(mktemp -d)"
trap 'rm -rf "${scratch:?}"' EXIT

# Prints the reason a check case fails, nothing if it passes.
check_case() {
  local d="$1" mout got rc want
  mout="$d/m.out"; [ -f "$mout" ] || mout="$d/run.out"
  if [ -f "$d/must-query" ]; then
    got="$("$bounds" queries "$d/props" "$mout" 2>&1)" || { echo "queries exited $?: $got" | head -3; return; }
    while IFS= read -r want; do
      grep -qxF -- "$want" <<<"$got" || { echo "queries do not print: $want"; return; }
    done <"$d/must-query"
  fi
  rc=0
  got="$("$bounds" check "$d/props" "$d/run.out" "$mout" 2>&1)" || rc=$?
  want="$(cat "$d/expected.rc")"
  if [ "$rc" != "$want" ]; then echo "exit $rc, expected $want; stdout: $(head -3 <<<"$got")"; return; fi
  if [ -f "$d/expected.stdout" ]; then
    [ "$got" = "$(cat "$d/expected.stdout")" ] || { echo "stdout differs; expected: $(cat "$d/expected.stdout")  got: $(head -3 <<<"$got")"; return; }
  else
    while IFS= read -r want; do
      grep -qxF -- "$want" <<<"$got" || { echo "stdout lacks: $want"; return; }
    done <"$d/expected.contains"
  fi
}

# Prints the reason an oracle case fails, nothing if it passes.
oracle_case() {
  local d="$1" name sb rc row want
  name="$(basename "$d")"
  sb="$scratch/$name"
  mkdir -p "$sb/use/lib/plugins" "$sb/jars" "$sb/corpus" "$sb/bin"
  : >"$sb/use/lib/use-gui.jar"; : >"$sb/jars/ModelValidatorPlugin.jar"; : >"$sb/jars/use-filmstrip.jar"
  printf 'model Fake\n\nclass A\nend\n\nclass B < A\nend\n' >"$sb/corpus/m.use"
  cp "$here/fake/java" "$sb/bin/java"; chmod +x "$sb/bin/java"
  rc=0
  PATH="$sb/bin:$PATH" FAKE_B_MAX="$(cat "$d/fake-b-max")" "$oraclerun" "$sb/use" "$sb/jars" "$sb/corpus" "$sb/out" >"$sb/run.log" 2>&1 || rc=$?
  want="$(cat "$d/expected.rc")"
  if [ "$rc" != "$want" ]; then echo "run.sh exit $rc, expected $want; $(tail -2 "$sb/run.log" | tr '\n' ' ')"; return; fi
  for bound in default wide; do
    row="$(awk -F'\t' -v b="$bound" '$1 == "m.use" && $2 == b { print $4 "\t" $8 }' "$sb/out/oracle.tsv" 2>/dev/null)"
    want="$(cat "$d/expected.$bound-row")"
    [ "$row" = "$want" ] || { echo "$bound row (check, note) is '$row', expected '$want'"; return; }
  done
  if [ -f "$d/expected.bounds-file" ]; then
    cmp -s "$d/expected.bounds-file" "$sb/out/cases/001/default.bounds.txt" || { echo "cases/001/default.bounds.txt differs from the expected content"; return; }
  fi
}

if [ "$#" -gt 0 ]; then names=("$@"); else mapfile -t names < <(cd "$here/cases" && find . -mindepth 1 -maxdepth 1 ! -name '.*' -printf '%f\n' | LC_ALL=C sort); fi
failed=0
for name in "${names[@]}"; do
  d="$here/cases/$name"
  if [ -f "$d/kind" ] && [ "$(cat "$d/kind")" = oracle ]; then reason="$(oracle_case "$d")"; else reason="$(check_case "$d")"; fi
  if [ -z "$reason" ]; then echo "PASS $name"; else echo "FAIL $name: $reason"; failed=1; fi
done
if [ "$failed" -eq 0 ]; then echo "ALL PASS"; else echo "SOME FAIL"; fi
[ "$failed" -eq 0 ]
