#!/bin/bash
# Public journey: .claude/skills/verify-tla-plugin/journeys/internal-error
# Hidden live check of issue #275: a throwable that is not a PluginError still ends the run with internal_error.
# Usage: live.sh USE_HOME TLC_JAR SCRATCH (absolute paths). Prints PASS live, or FAIL <case> per failed case.
set -u
H=$1; TLC=$2; S=$3
fail=0

model() { # model FILE INVARIANT_BODY
	cat > "$1" <<M
@tla(invariants="every-state")
model Deep

@tla(objects="1", step="new")
class C
attributes
  n : Integer init: 0
operations
  @tla(step="call")
  inc()
  begin
    self.n := self.n + 1
  end
  pre below: self.n < 2
end

constraints
context C
  inv deep: $2 >= 0
M
}

terms() { # terms FIRST N: FIRST + 0 + 0 ... (N times)
	local s=$1; for ((i = 0; i < $2; i++)); do s="$s + 0"; done; echo "$s"
}

# run CASE JVM_FLAG INVARIANT TLA_ARGS EXIT OUTCOME MESSAGE_PREFIX FILES
run() {
	local c=$1 flag=$2 inv=$3 args=$4 want_exit=$5 want_outcome=$6 want_msg=$7 want_files=$8
	local d="$S/live/$c"
	rm -rf "$d"; mkdir -p "$d/out"
	model "$d/deep.use" "$inv"
	printf 'tla %s out\nexit\n' "$args" > "$d/s.cmd"
	(cd "$d" && timeout 300 java $flag -jar "$H/lib/use-gui.jar" -H="$H" -nogui -nr -q deep.use s.cmd > run.txt 2>&1)
	local got_exit=$?
	local got_files; got_files=$(cd "$d/out" && ls | tr '\n' ' ' | sed 's/ $//')
	local got; got=$(python3 -I -c '
import json, sys
try:
    v = json.load(open(sys.argv[1]))
except Exception:
    print("none|"); sys.exit()
print(v.get("outcome", "") + "|" + v.get("message", ""))' "$d/out/tla-verdict.json")
	local got_outcome=${got%%|*} got_msg=${got#*|}
	if [ "$got_exit" != "$want_exit" ] || [ "$got_outcome" != "$want_outcome" ] || [ "${got_msg#"$want_msg"}" = "$got_msg" -a -n "$want_msg" ] \
		|| [ "$got_files" != "$want_files" ]; then
		echo "FAIL $c exit=$got_exit outcome=$got_outcome message=${got_msg:0:80} files=[$got_files]"
		fail=1
	fi
}

run read-stack-overflow "-Xss512k" "$(terms 0 1500)" "" 2 internal_error "java.lang.StackOverflowError" "tla-verdict.json"
run core-out-of-memory "-Xmx256m" "$(terms self.n 24)" "" 2 internal_error "java.lang.OutOfMemoryError" "tla-verdict.json"
run tlc-runtime-exception "-Djava.io.tmpdir=$S/live/missing" "self.n" "-check -tlc $TLC" 2 internal_error "java.io.UncheckedIOException" "tla-verdict.json"
run keep-generated "" "$(terms self.n 3)" "" 0 generated "" "Deep.cfg Deep.tla tla-verdict.json"
rm -rf "$S/live"
[ $fail = 0 ] && echo "PASS live"
exit $fail
