#!/usr/bin/env bash
# A W process whose Rel step fails (assignment through an undefined object): USE vs the generated spec.
set -u
r=$SCRATCH/u7/review-1
mkdir -p "$r/fail"; cd "$r/fail"
sed -e 's/^  id : String$/  id : String\n  other : Lock/' -e 's/^    label Rel: self.l.free := true$/    label Rel: self.other.free := true/' \
    -e 's/^context Lock inv EnP2.*$/context Lock inv NoStuck: W.allInstances()->forAll(w | w.oclIsEnabled() or not w.oclIsEnabled())/' \
    "$r/out/w/lock.use" > f.use
grep -n 'other\|NoStuck' f.use
printf '!create l : Lock\n!l.setup()\nstep W1\nstep W1 1 3\nstep\n?W1.oclIsEnabled()\ncheck\nexit\n' > u.cmd
printf 'tlaops model gen\nexit\n' > g.cmd
U="$r/out/use"
for c in u g; do timeout 600 java -Djava.awt.headless=true -jar "$U/lib/use-gui.jar" -nogui -nr f.use $c.cmd </dev/null 2>&1 | grep -v '^Picked' > $c.txt; done
tail -25 u.txt; grep tlaops g.txt; grep -v translated gen/ops.tsv
cd gen && timeout 300 java -cp "$TLA2TOOLS" tlc2.TLC -workers 1 -config UseOps.cfg UseOps </dev/null > tlc.txt 2>&1; grep -E 'violated|No error|distinct|Error' tlc.txt
