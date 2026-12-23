#!/usr/bin/env bash
# Public journey: .claude/skills/verify-tla-plugin-expr/expr_check.py
# Usage: live.sh USE_HOME TLC_JAR SCRATCH (absolute paths). Prints PASS live, or FAIL <case> with exit 1.
# Drives the real USE shell under -q on a model with a 40-term expression over an attribute.
set -uo pipefail
home=$1 jar=$2 dir=$3
unset JAVA_TOOL_OPTIONS _JAVA_OPTIONS
fail() { echo "FAIL $1"; exit 1; }
rm -rf "$dir/live"; mkdir -p "$dir/live"; cd "$dir/live" || fail scratch
terms=self.n; for _ in $(seq 39); do terms="$terms + self.n"; done
undef=$terms; undef="$undef + self.u"; for _ in $(seq 10); do undef="$undef + 1"; done
model() { # model FILE EXPECTED: the sum of 40 terms is EXPECTED * n in USE and in TLC
	cat > "$1" <<M
@tla(init="World::setup", invariants="every-state")
model Live
@tla(objects="1")
class World
operations
  setup()
  begin
    declare c : C;
    c := new C;
    c.n := 1
  end
end
@tla(objects="1")
class C
attributes
  n : Integer
  u : Integer
operations
  @tla(step="call")
  inc()
  begin
    self.n := self.n + 1
  end
  pre below: self.n < 3
end
constraints
context C inv sum: $terms = $2 * self.n
context C inv undefined: ($undef).isUndefined()
M
}
run() { timeout 60 java -Xmx512m -jar "$home/lib/use-gui.jar" -H="$home" -nogui -nr -q "$1" "$2" > "$3" 2>&1; }
printf 'tla -check -tlc %s out\nexit\n' "$jar" > tla.cmd
printf '!create w : World\n!w.setup()\ncheck\n!C.allInstances()->any(true).inc()\ncheck\n!C.allInstances()->any(true).inc()\ncheck\nexit\n' > use.cmd
model good.use 40; model bad.use 41
run good.use use.cmd use.out || fail use-good
run good.use tla.cmd tla.out || fail translate-and-check
size=$(wc -c < out/Live.tla) || fail no-spec
[ "$size" -lt 20000 ] || fail "size $size"
run bad.use use.cmd use-bad.out && fail use-accepts-wrong-sum
# 12 is TLC's status for a violated invariant.
run bad.use tla.cmd tla-bad.out; status=$?
[ "$status" -eq 12 ] || fail "wrong-sum-status $status"
echo "PASS live"
