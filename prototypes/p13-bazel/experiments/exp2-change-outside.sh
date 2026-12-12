#!/usr/bin/env bash
# Experiment 2: a change outside the part reruns nothing of it; a change inside reruns only what depends on it.
. "$(dirname "$0")/common.sh"
T="//.claude/skills/verify-tla-plugin-steps:steps_test //plugins/TlaPlugin:store_test //plugins/TlaPlugin:core_test"
log=$(mktemp)
run() { bz "$OUT_ROOT" test $T --test_summary=short >"$log" 2>&1; echo "exit $?"; digest "$log"; }
mv_src=$(find plugins/ModelValidator -name '*.java' | LC_ALL=C sort | head -1)
doc=README.md
tlc_src=plugins/TlaPlugin/src/main/java/org/tzi/use/tla/tlc/$(ls plugins/TlaPlugin/src/main/java/org/tzi/use/tla/tlc | head -1)
store_test=plugins/TlaPlugin/src/test/java/org/tzi/use/tla/store/SpecWriterTest.java
cp "$tlc_src" "$log.bak"
step "2.0 warm the cache"; run
step "2.1 a ModelValidator source and a doc change ($mv_src, $doc)"
echo "// p13 probe" >>"$mv_src"; echo "p13 probe" >>"$doc"
run
git checkout -- "$mv_src" "$doc"
echo "(settle: back to the committed sources)"; run
step "2.2 a comment appended at the end of a plugin source of package tlc ($tlc_src): javac reruns, the class is identical"
echo "// p13 probe" >>"$tlc_src"
bz "$OUT_ROOT" test $T --test_summary=short --explain="$log.explain" --verbose_explanations >"$log" 2>&1; echo "exit $?"; digest "$log"
echo "actions Bazel reran, from --explain:"; grep -E '^  Executing action' "$log.explain" | sed 's/:.*//' | sort | uniq -c
grep -E 'Executing action' "$log.explain" | sed -E 's/^ *Executing action .([^:]*).*/\1/' | head -20
cp "$log.bak" "$tlc_src"
echo "(settle: back to the committed sources)"; run
step "2.3 a code change in package tlc: a new public constant"
sed -i 's/^public final class TlcRunner {/&\n\tpublic static final int P13_PROBE = 1;/' "$tlc_src"
grep -n P13_PROBE "$tlc_src"
bz "$OUT_ROOT" test $T --test_summary=short --explain="$log.explain" --verbose_explanations >"$log" 2>&1; echo "exit $?"; digest "$log"
grep -E 'Executing action' "$log.explain" | sed -E 's/^ *Executing action .([^:]*).*/\1/' | head -20
cp "$log.bak" "$tlc_src"
echo "(settle: back to the committed sources)"; run
step "2.4 a code change to a test source of package store ($store_test): a new constant"
sed -i 's/^class SpecWriterTest {/&\n\tstatic final int P13_PROBE = 1;/' "$store_test"; grep -n P13_PROBE "$store_test"
bz "$OUT_ROOT" test $T --test_summary=short --explain="$log.explain" --verbose_explanations >"$log" 2>&1; echo "exit $?"; digest "$log"
grep -E 'Executing action' "$log.explain" | sed -E 's/^ *Executing action .([^:]*).*/\1/' | head -20
git checkout -- "$store_test"
step "2.5 back to the committed sources"; run
git status --short -- plugins docs
rm -f "$log" "$log.explain" "$log.bak"
