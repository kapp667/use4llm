#!/usr/bin/env bash
# Runs TLC on the U9c refinement probes and writes <module>-tlc.txt next to them. Needs $TLA2TOOLS.
set -u; cd "$(dirname "$0")"
java -cp "$TLA2TOOLS" pcal.trans -nocfg RaceLast.tla </dev/null >/dev/null 2>&1
for m in LockedRight LockedWrong RaceRefines; do
  [ -f "$m.cfg" ] || printf 'SPECIFICATION Spec\nPROPERTY Refines\n' > "$m.cfg"
  java -cp "$TLA2TOOLS" tlc2.TLC -workers 1 -metadir "st-$m" -config "$m.cfg" "$m" </dev/null > "$m-tlc.txt" 2>&1
  rm -rf "st-$m"; echo "$m: $(grep -hE 'is violated|No error has been found' "$m-tlc.txt" | head -1)"
done
