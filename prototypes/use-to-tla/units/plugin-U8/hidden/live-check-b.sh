#!/usr/bin/env bash
# Hidden live check of U8 (C9, C10): a procedure call inside a choice is refused, as USE fails it.
# The model calls a procedure inside an if that sits in an either branch. USE fails `step p 1`
# (no label, goto or end of a turn follows the call); the plugin must refuse with UNKNOWN_STATEMENT,
# exit 2 under -q and write no file. Usage: live-check-b.sh <worktree> <tla2tools.jar>
# BAZEL_OUTPUT_BASE, when set, is passed to bazel as --output_base.
# Public journey: .claude/skills/verify-tla-plugin-process/SKILL.md
set -u
checkout=$(cd "$1" && pwd)
tlc=$(cd "$(dirname "$2")" && pwd)/$(basename "$2")
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
cd "$checkout" || exit 2
bazel ${BAZEL_OUTPUT_BASE:+--output_base=$BAZEL_OUTPUT_BASE} build //use-assembly:use_home > "$work/build.log" 2>&1 || { tail -20 "$work/build.log"; echo "FAIL build"; exit 1; }
home=$(bazel ${BAZEL_OUTPUT_BASE:+--output_base=$BAZEL_OUTPUT_BASE} info bazel-bin 2>/dev/null)/use-assembly/use_home
cat > "$work/model.use" <<'EOF'
@tla(init="World::setup", invariants="every-state")
model NestedCall

@tla(objects="1")
class World
operations
  setup()
  begin
    declare c : C, p : P;
    c := new C;
    c.n := 0;
    p := new P;
    p.c := c
  end
end

@tla(objects="1")
class C
attributes
  n : Integer
operations
  add(k : Integer)
  begin
    label A1: self.n := self.n + k;
    label A2: self.n := self.n * 2
  end
end

@tla(objects="1")
class P
attributes
  c : C
  t : Integer
operations
  process run()
  begin
    label Pick: either self.t := 1 | if self.c.n < 1 then self.c.add(3) end end;
    label Fin: self.t := self.c.n
  end
end
EOF
printf 'tla -check -tlc %s out\n' "$tlc" > "$work/script.cmd"
printf '!create c : C\n!set c.n := 0\n!create p : P\n!set p.c := c\nstep p 2\n?c.n\n' > "$work/step.cmd"
cd "$work" || exit 2
run() { java -jar "$home/lib/use-gui.jar" -H="$home" -nogui -nr "$@" < /dev/null 2>&1 | grep -v '^Picked up'; }
# The model witnesses the defect only while USE fails the call.
run model.use step.cmd > step.txt
grep -E '^Error|^-> ' step.txt
if ! grep -q "Procedure \`C::add' is called from \`self.c.add(3)', which no label, goto or end of a loop turn or body follows" step.txt; then
	echo "FAIL live nested-call: USE no longer fails the call inside the either branch; the check is stale"
	exit 1
fi
java -jar "$home/lib/use-gui.jar" -H="$home" -nogui -nr -q model.use script.cmd < /dev/null > /dev/null 2>&1; code=$?
rm -rf out
run model.use script.cmd > out.txt
grep '^Error' out.txt
echo "exit code: $code; files: $(ls out 2>/dev/null | tr '\n' ' ')"
want='Error: tla: UNKNOWN_STATEMENT P::run: a procedure call inside an either branch (a procedure call needs a label, a goto or the end of a loop turn or body after it) is not supported.'
if [ "$code" -eq 2 ] && grep -qxF "$want" out.txt && [ ! -e out/NestedCall.tla ]; then
	echo "PASS live nested-call: the call inside an either branch is refused, as USE fails it"
	exit 0
fi
echo "FAIL live nested-call: expected the UNKNOWN_STATEMENT refusal, exit 2 and no file; the plugin is wrong in silence"
exit 1
