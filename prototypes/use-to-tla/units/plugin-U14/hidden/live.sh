#!/bin/bash
# Hidden live check of U14. Builds nothing.
# Usage: live.sh USE_HOME TLC_JAR SCRATCH
# Prints one "FAIL <case>" line per failing case and exits 1, or prints "PASS live" and exits 0.
set -u
H=$1; J=$2; S=$3
here=$(cd "$(dirname "$0")" && pwd)
rm -rf "$S"; mkdir -p "$S"
failed=0
fail() { echo "FAIL $1"; failed=1; }

# run CASE MODEL [COMMAND]: the transcript without -q in $S/CASE/t.txt, the -q exit status in $S/CASE/q.txt.
run() {
	local d="$S/$1"
	mkdir -p "$d"; cp "$here/models/$2" "$d/"
	printf '%s\n' "${3:-tla -check -tlc $J out}" > "$d/c.cmd"
	(cd "$d" && java -Djava.util.prefs.userRoot=. -Djava.io.tmpdir=. -jar "$H/lib/use-gui.jar" -H="$H" -nogui -nr "$2" c.cmd </dev/null > t.txt 2>&1)
	(cd "$d" && java -Djava.util.prefs.userRoot=. -Djava.io.tmpdir=. -jar "$H/lib/use-gui.jar" -H="$H" -nogui -nr -q "$2" c.cmd </dev/null > /dev/null 2>&1; echo $? > q.txt)
}
has() { grep -qF -- "$2" "$S/$1/t.txt"; }
exits() { [ "$(cat "$S/$1/q.txt")" = "$2" ]; }
kept() { [ -f "$S/$1/out/$2.tla" ] && [ -f "$S/$1/out/$2.cfg" ]; }
gone() { ! ls "$S/$1/out/"*.tla >/dev/null 2>&1; }

# The plan's live check: Cars with objects="1" is refused, with its scope line, and exits 2 under -q.
run cars cars1.use
has cars "tla: scope actions=none left_alone=Car::increaseMileage invariants=MileageNotNegative properties=none distinct_states=1 initial_states=1" \
	&& has cars "tla: ONLY_INITIAL_STATES Cars: TLC found 1 distinct states, all of them initial, so the invariants were checked on the initial states only; Next declares no action" \
	&& exits cars 2 && gone cars || fail cars-only-initial-states

# A pass prints its scope line and exits 0 (n-3).
run fire fire.use
has fire "tla: scope actions=Counter_new,Counter_tick left_alone=Counter::reset invariants=Small properties=none distinct_states=5 initial_states=1" \
	&& exits fire 0 && kept fire Fire || fail fire-scope-line

# A step that never fires, next to one that does, still passes (n-4, the run with more distinct states).
run neverfire neverfire.use
has neverfire "tla: scope actions=Counter_new,Counter_tick left_alone=Counter::reset invariants=Small properties=none distinct_states=2 initial_states=1" \
	&& exits neverfire 0 || fail neverfire-passes

# #256: no step declared, and a step that never leaves the initial state, are both refused.
run nostep nostep.use
has nostep "tla: ONLY_INITIAL_STATES NoStep: " && has nostep "Next declares no action" && exits nostep 2 && gone nostep || fail 256-nostep
run selfloop selfloop.use
has selfloop "tla: ONLY_INITIAL_STATES SelfLoop: " && has selfloop "no action of Next leads to a new state" && exits selfloop 2 && gone selfloop || fail 256-selfloop

# #238: a key on an element that the settings table does not name is refused with the element as site.
for c in "a238attr Counter::n an attribute" "a238pre Counter::tick::below a precondition" "a238post Counter::tick::p a postcondition" \
	"a238assoc Self an association" "a238end Self::a an association end" "a238enum Color an enumeration"; do
	set -- $c; m=$1; site=$2; shift 2
	run "$m" "$m.use"
	has "$m" "tla: SETTING_WRONG_ELEMENT $site: @tla key 'fair' is not allowed on $*;" && exits "$m" 2 && gone "$m" || fail "238-$m"
done

# #252: a quantifier over an undefined collection is undefined, as USE's check gives, so the run passes.
run quant quant.use
has quant "tla: scope actions=C_new left_alone=none invariants=AllPos properties=none distinct_states=2 initial_states=1" && exits quant 0 || fail 252-quantifier

# #220 item 4: a process created through a call stays refused.
run late late220.use
has late "tla: LATE_PROCESS_CREATION C::mk: " && exits late 2 || fail 220-late-process-creation

# #233 item 1 and #239: TlcRunner on fresh files, then on a hand-edited body of each module with its header kept.
run locked locked.use "tla out"
cp="$H/lib/plugins/TlaPlugin.jar:$(find "$H/lib" -maxdepth 1 -name "*.jar" | tr "\n" ":")"
mixed() { java -cp "$cp" "$here/Mixed.java" "$S/locked/out" "$J" 2>/dev/null | grep -v 'Picked up'; }
fresh=$(mixed)
case "$fresh" in "Ok[value=NoError[distinct=17, initial=1, graph=Optional.empty]]") ;; *) fail "239-initial-count ($fresh)" ;; esac
cp "$S/locked/out/LockedAtomic.tla" "$S/atomic.bak"
sed -i 's/^Next == .*/Next == FALSE/' "$S/locked/out/LockedAtomic.tla"
case "$(mixed)" in *OUTPUT_MIXED*) ;; *) fail 233-edited-atomic ;; esac
cp "$S/atomic.bak" "$S/locked/out/LockedAtomic.tla"
sed -i 's/^Next == .*/Next == FALSE/' "$S/locked/out/Locked.tla"
case "$(mixed)" in *OUTPUT_MIXED*) ;; *) fail 233-edited-main ;; esac

[ "$failed" = 0 ] && echo "PASS live"
exit "$failed"
