#!/usr/bin/env bash
# Settle by runs what tlaops produces for each construct of tla-inventory.tsv.
# Usage: probe.sh <out dir>
# Env: USE_FORK (the fork checkout; its use-core and use-gui jars are built if missing),
#      USE_RELEASE (an unpacked USE 7.5.0), TLA2TOOLS (tla2tools.jar).
# Builds a USE home and the translator, runs tlaops, SANY and TLC on each probe model under
# probes/, loads each model under probes/noform/ to see USE reject it, writes <out dir>/results.tsv,
# and exits 1 if a row of tla-inventory.tsv claims what the runs do not show (probe_check.py).
set -euo pipefail
here="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
tr="$here/../../translator"
out="${1:?out dir}"; fork="${USE_FORK:?set USE_FORK}"; rel="${USE_RELEASE:?set USE_RELEASE}"; tla="${TLA2TOOLS:?set TLA2TOOLS}"
rm -rf "$out"; mkdir -p "$out"; out="$(cd "$out" && pwd)"

echo "== build: the fork's USE home and the translator"
if [ ! -f "$fork/use-core/target/use-core-7.5.0.jar" ] || [ ! -f "$fork/use-gui/target/use-gui.jar" ]; then
  (cd "$fork" && { mvn -q -B -o -pl use-core,use-gui -am package -DskipTests || mvn -q -B -pl use-core,use-gui -am package -DskipTests; } >"$out/mvn.txt" 2>&1)
fi
cp -r "$rel" "$out/use"
cp "$fork/use-core/target/use-core-7.5.0.jar" "$out/use/lib/"
cp "$fork/use-gui/target/use-gui.jar" "$out/use/lib/use-gui.jar"
rm -f "$out/use/lib/plugins"/ModelValidatorPlugin*.jar "$out/use/lib/plugins"/use2tla*.jar
"$tr/build.sh" "$out/use" >"$out/build.txt" 2>&1
cp "$tr/build/use2tla.jar" "$out/use/lib/plugins/"

usecmd() { # <model> <cmd file>
  timeout 300 java -Djava.awt.headless=true -jar "$out/use/lib/use-gui.jar" -nogui -nr "$1" "$2" </dev/null 2>&1 | grep -v '^Picked up' || true
}
: >"$out/results.tsv"
cd "$out"

echo "== model probes: tlaops, SANY, TLC"
for f in "$here"/probes/*.use; do
  p="$(basename "$f" .use)"; mkdir -p "work/$p"; cp "$f" "work/$p/$p.use"
  # probes/<p>.pre holds shell commands to run first, for example the constants line of a model with constants.
  { [ -f "$here/probes/$p.pre" ] && cat "$here/probes/$p.pre"; printf 'tlaops model %s\nexit\n' "$out/gen/$p"; } >"work/$p/gen.cmd"
  (cd "work/$p" && usecmd "$p.use" gen.cmd) >"work/$p/use.txt"
  grep 'tlaops:' "work/$p/use.txt" | sed "s|$out/||g" >"work/$p/msg.txt" || true
  echo "  $p: $(head -1 "work/$p/msg.txt" | cut -c1-150)"
  if [ -f "gen/$p/UseOps.tla" ]; then
    (cd "gen/$p" && java -cp "$tla" tla2sany.SANY UseOps.tla >sany.txt 2>&1 || true)
    (cd "gen/$p" && timeout 300 java -XX:+UseParallelGC -cp "$tla" tlc2.TLC -workers 1 -metadir st -config UseOps.cfg UseOps </dev/null >tlc.txt 2>&1 || true)
  fi
done

echo "== noform probes: USE and tlaops must reject each model"
mkdir -p work/noform
for f in "$here"/probes/noform/*.use; do
  n="$(basename "$f" .use)"; cp "$f" "work/noform/$n.use"
  printf 'tlaops model %s\nexit\n' "$out/gen/noform-$n" >"work/noform/$n.cmd"
  (cd work/noform && usecmd "$n.use" "$n.cmd") >"work/noform/$n.txt"
done

python3 -I "$here/probe_check.py" "$out" "$here/tla-inventory.tsv" "$here/probes"
