#!/bin/bash
# live-check.sh <worktree> [output base]: builds the USE home of the worktree, runs the repros of issues #38 and #39,
# and prints PASS when a step that runs after an undone failed step (or a false oclIsEnabled() trial) still checks the
# postconditions of the held process and procedure calls, else FAIL.
set -u
W=$1
D=$(cd "$(dirname "$0")" && pwd)
OB=${2:-$D/../../ob}
export PATH=/usr/local/bin:/usr/bin:/bin:/opt/node22/bin BAZEL_DO_NOT_DETECT_CPP_TOOLCHAIN=1
(cd "$W" && bazel --output_base="$OB" build --symlink_prefix=/ //use-assembly:use_home) >/dev/null 2>&1 || { echo "FAIL build"; exit 2; }
H=$(cd "$W" && bazel --output_base="$OB" info --symlink_prefix=/ bazel-bin 2>/dev/null)/use-assembly/use_home
T=$(mktemp -d)
cat > "$T/undo.use" <<'EOF'
model Undo

class C
attributes
  n : Integer
  d : Integer
  m : Integer
operations
  bump()
  begin
    label P1: self.n := self.n + 1;
    label P2: self.n := self.n + 5; assert self.d > 0; self.m := self.m + 1
  end
  post Small: self.n < 5
  process run()
  begin
    label A: self.m := 0;
    label B: self.bump();
    label C: self.m := self.m + 10; assert self.d > 0;
    label D: self.m := self.m + 100
  end
  post Few: self.m < 50
end
EOF
P='!create p : C'
# name | commands | line the transcript must hold
printf '%s\n' "$P" '!p.n := -10' '!p.d := 1' '!p.m := 0' 'step p' 'step p' 'step p' 'step p' '!p.d := 0' 'step p' '!p.d := 1' 'step p' 'step p' 'c' 'step' '?Tuple{n = p.n, m = p.m}' > "$T/r38.cmd"
printf '%s\n' "$P" '!p.n := 0' '!p.d := 0' '!p.m := 0' 'step p' 'step p' 'step p' 'step p' '!p.d := 1' 'step p' 'c' 'step' '?Tuple{n = p.n, m = p.m}' > "$T/r39.cmd"
printf '%s\n' "$P" '!p.n := 0' '!p.d := 0' '!p.m := 0' 'step p' 'step p' 'step p' '?p.oclIsEnabled()' '!p.d := 1' 'step p' 'c' 'step' '?Tuple{n = p.n, m = p.m}' > "$T/r39e.cmd"
ok=1
check() { # name, expected listing, expected query
	out=$(cd "$T" && java -jar "$H/lib/use-gui.jar" -H="$H" -nogui -nr undo.use "$1.cmd" 2>&1)
	if grep -q "^Error: postcondition false" <<<"$out" && grep -qx "$2" <<<"$out" && grep -qF -- "$3" <<<"$out"; then
		echo "  $1 ok"
	else
		echo "  $1 wrong: $(grep -E '^(Error|Process|->)' <<<"$out" | tail -4 | tr '\n' '|')"; ok=0
	fi
}
check r38 "Process p at label D." "-> Tuple{n=-4,m=11}"
check r39 "Process p at label P2 in C::bump." "-> Tuple{n=1,m=0}"
check r39e "Process p at label P2 in C::bump." "-> Tuple{n=1,m=0}"
rm -rf "$T"
[ $ok = 1 ] && echo PASS || { echo FAIL; exit 1; }
