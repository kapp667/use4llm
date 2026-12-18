#!/bin/bash
# U15 hidden live check. Builds nothing.
# usage: live.sh <USE_HOME> <TLC_JAR> <scratch dir>
# Prints "PASS live", or one "FAIL <case>: <detail>" line per failing case, and exits 0 or 1.
set -u
USE_HOME=$(realpath -m "$1"); TLC_JAR=$(realpath -m "$2"); S=$(realpath -m "$3")
rm -rf "$S"; mkdir -p "$S/tmp"
fails=0
fail() { echo "FAIL $1: $2"; fails=$((fails + 1)); }

model() { # name, then the text on stdin
  cat > "$S/$1.use"
}

model fire <<'EOF'
@tla(domain_Integer="0..5", invariants="every-state")
model Fire

@tla(objects="1", step="new")
class Counter
attributes
  n : Integer init: 0
operations
  @tla(step="call")
  tick()
  begin
    self.n := self.n + 1
  end
  pre below: self.n < 3
end

constraints
context Counter inv Small: self.n <= 3
EOF
model inv <<'EOF'
@tla(domain_Integer="0..5", invariants="every-state")
model Inv

@tla(objects="1", step="new")
class Counter
attributes
  n : Integer init: 0
operations
  @tla(step="call")
  tick()
  begin
    self.n := self.n + 1
  end
  pre below: self.n < 3
end

constraints
context Counter inv Small: self.n <= 1
EOF
model refused <<'EOF'
model Refused

@tla(objects="1")
class A
attributes
  r : Real init: 0.5
operations
  @tla(step="call")
  bump()
  begin
    self.r := self.r + 1.0
  end
end
EOF
model unbounded <<'EOF'
@tla(domain_Integer="0..5")
model Unbounded

@tla(objects="1", step="new")
class Counter
attributes
  n : Integer init: 0
operations
  @tla(step="call")
  tick()
  begin
    self.n := self.n + 1
  end
end
EOF

# run <case> <model> <script lines...>: runs use -q in $S/<case>, output folder $S/<case>/out; sets $code
run() {
  local c=$1 m=$2; shift 2
  local d="$S/$c"; mkdir -p "$d"
  printf '%s\n' "$@" > "$d/script.cmd"
  (cd "$d" && timeout 120 java -Djava.io.tmpdir="$S/tmp" -Djava.util.prefs.userRoot="$d" \
    -jar "$USE_HOME/lib/use-gui.jar" -H="$USE_HOME" -nogui -nr -q "$S/$m.use" script.cmd \
    > "$d/transcript.txt" 2>&1 < /dev/null)
  code=$?
}

# verdict <case> <field>: prints the field of out/tla-verdict.json, or MISSING
verdict() {
  python3 -I -c 'import json,sys
try:
    v = json.load(open(sys.argv[1]))
except Exception:
    print("MISSING"); sys.exit()
x = v.get(sys.argv[2], "ABSENT")
print(json.dumps(x) if isinstance(x, (list, dict)) else x)' "$S/$1/out/tla-verdict.json" "$2"
}

# expect <case> <status> <outcome>: the exit status, exit_status and outcome of the verdict file agree
expect() {
  local c=$1 st=$2 oc=$3
  [ "$code" = "$st" ] || fail "$c" "exit status $code, expected $st"
  local vs vo; vs=$(verdict "$c" exit_status); vo=$(verdict "$c" outcome)
  [ "$vs" = "$code" ] || fail "$c" "tla-verdict.json exit_status $vs, exit status $code"
  [ "$vo" = "$oc" ] || fail "$c" "tla-verdict.json outcome $vo, expected $oc"
}

CHECK="tla -check -tlc $TLC_JAR out"

run refused refused "$CHECK"; refused_code=$code
expect refused 4 refused
[ "$(verdict refused refusals | python3 -I -c 'import json,sys; print(sorted({r["code"] for r in json.load(sys.stdin)}))' 2>/dev/null)" = "['REAL_TYPE', 'UNKNOWN_OPERATION']" ] \
  || fail refused-codes "refusals in tla-verdict.json: $(verdict refused refusals)"
left=$(cd "$S/refused/out" 2>/dev/null && ls ./*.tla ./*.cfg 2>/dev/null | tr '\n' ' ')
[ -z "$left" ] || fail refused-files "a refused run left $left"

run invariant inv "$CHECK"; inv_code=$code
expect invariant 12 invariant_violated
[ "$(verdict invariant violated)" = '["Small"]' ] || fail invariant-names "violated is $(verdict invariant violated)"

run pass fire "$CHECK"; pass_code=$code
expect pass 0 pass

distinct=$(printf '%s\n' "$refused_code" "$inv_code" "$pass_code" | sort -u | wc -l)
[ "$distinct" = 3 ] || fail distinct "exit statuses $refused_code $inv_code $pass_code are not three distinct values"

run pass-exit fire "$CHECK" exit
[ "$code" = 0 ] || fail pass-exit "a pass then exit gives $code, expected 0"

run pass-use-error fire "$CHECK" '!create x : NoSuchClass'
[ "$code" = 2 ] || fail pass-use-error "a pass then a USE error gives $code, expected 2"

start=$(date +%s.%N)
run timeout unbounded "tla -check -timeout 5 -tlc $TLC_JAR out"
took=$(python3 -I -c "import sys; print(round(float(sys.argv[2]) - float(sys.argv[1]), 1))" "$start" "$(date +%s.%N)")
expect timeout 5 timeout
verdict timeout refusals | grep -q '"code": "TLC_TIMEOUT"' || fail timeout-code "tla-verdict.json names no TLC_TIMEOUT: $(verdict timeout refusals)"
python3 -I -c "import sys; sys.exit(0 if float(sys.argv[1]) <= 10 else 1)" "$took" || fail timeout-wall "the run took ${took}s, more than 10 s"
if pgrep -f "$S/tmp" > /dev/null; then fail timeout-process "a TLC process is left"; pkill -9 -f "$S/tmp"; fi

if [ "$fails" = 0 ]; then echo "PASS live"; exit 0; fi
exit 1
