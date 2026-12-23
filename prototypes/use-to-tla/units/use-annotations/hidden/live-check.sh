#!/usr/bin/env bash
# The live check of UA: a repeated annotation name or key is a compile error, and no annotation is lost. Drives the
# real USE shell with the TLA+ plugin on models written here. Prints one line per claim: PASS <id>, or FAIL <id> and
# what differs. Exits 1 when a claim fails. Each run works in a new folder under <work dir> and deletes nothing.
# Public journey: .claude/skills/verify-use/journeys/annotation-repeated
# Usage: live-check.sh <USE home> <TlaPlugin.jar> <tla2tools.jar> <work dir>
set -uo pipefail
unset JAVA_TOOL_OPTIONS _JAVA_OPTIONS
if [ "$#" -ne 4 ]; then echo "usage: live-check.sh <USE home> <TlaPlugin.jar> <tla2tools.jar> <work dir>" >&2; exit 2; fi
USE_HOME=$(cd "$1" && pwd) && PLUGIN=$(realpath -e "$2") && TLC=$(realpath -e "$3") || exit 2
mkdir -p "$4" && WORK=$(mktemp -d "$(realpath "$4")/live.XXXXXX") || exit 2
mkdir -p "$WORK$HOME/plugins" "$WORK/run" || exit 2
for p in "$USE_HOME"/*; do [ "$(basename "$p")" = lib ] || ln -s "$p" "$WORK$HOME "$p")"; done
for p in "$USE_HOME"/lib/*; do [ "$(basename "$p")" = plugins ] || ln -s "$p" "$WORK$HOME/$(basename "$p")"; done
cp "$PLUGIN" "$WORK$HOME/plugins/TlaPlugin.jar" || exit 2
cd "$WORK/run" || exit 2

cat > tank-body.txt <<'M'
#model Tank
#enum Level { low, high }
#dataType Volume
operations
  Volume(litres : Integer)
  #double() : Integer = self.litres * 2
constraints
  #inv full: self.litres >= 0
end
#signal Alarm
attributes
  #code : Integer
constraints
  #inv known: self.code > 0
end
#abstract class Vessel
attributes
  #load : Integer
operations
  #free() : Integer = 10 - self.load
    #post bounded: result <= 10
  #drain()
  begin
    self.load := 0
  end
    #pre some: self.load > 0
constraints
  #inv below: self.load <= 10
end
class Valve
end
#associationclass Pipe between
  #Vessel[*] role source
  #Valve[*] role via
attributes
  #width : Integer
operations
  #area() : Integer = self.width * self.width
constraints
  #inv wide: self.width > 0
end
#composition Rig between
  #Vessel[1] role owner
  #Valve[*] role parts
end
constraints
context Vessel
  #inv above: self.load >= 0
context Vessel::drain()
  #pre again: true
  #post empty: self.load = 0
M
python3 - <<'PY'
text = open("tank-body.txt").read()
name = "Annotation `@note' is repeated. An element takes each annotation once."
key = "Key `by' is repeated in annotation `@note'. An annotation takes each key once."
def build(file, ann, second, msg):
    out, errors = [], []
    for i, line in enumerate(text.splitlines(), 1):
        at = line.find("#")
        if at >= 0:
            errors.append("%s:%d:%d: %s" % (file, i, at + second, msg))
            line = line.replace("#", ann + " ")
        out.append(line)
    open(file, "w").write("\n".join(out) + "\n")
    open(file + ".errors", "w").write("\n".join(errors) + "\n")
a = '@note(by="ann") @owner() @note(at="3")'
build("allnames.use", a, a.rindex("note"), name)
b = '@note(by="ann", at="3", by="bob")'
build("allkeys.use", b, b.rindex("by="), key)
build("allonce.use", '@note(by="ann", at="3") @owner()', 0, "")
PY
cat > same.use <<'M'
model Same
@note(by="ann") @note(by="ann")
@note(by="ann")
class Vessel
end
M
printf '%s: %s\n' same.use:2:17 "Annotation \`@note' is repeated. An element takes each annotation once." \
	same.use:3:1 "Annotation \`@note' is repeated. An element takes each annotation once." > same.use.errors
cat > keys3.use <<'M'
model Keys3
class Vessel
attributes
  @note(by="ann", by="ann",
    by="cy") load : Integer
end
M
printf '%s: %s\n' keys3.use:4:18 "Key \`by' is repeated in annotation \`@note'. An annotation takes each key once." \
	keys3.use:5:4 "Key \`by' is repeated in annotation \`@note'. An annotation takes each key once." > keys3.use.errors
cat > distinct.use <<'M'
@note(by="ann", By="bob") @Note(by="cy") @owner()
model Distinct
@note(by="dan")
class Vessel
attributes
  @note(by="eve") @owner() load : Integer
  @note(by="eve") spare : Integer
end
M
cat > plain.use <<'M'
model Plain
class Vessel
attributes
  load : Integer
end
M
printf 'context Vessel\n  @note(by="ann") @note(by="bob") inv more: true\n' > twice.inv
printf 'context Vessel\n  @note(by="ann") @owner() inv more: true\n' > once.inv
cat > tap.txt <<'M'
@tla(init="Tap::open")
model Tap
@tla(objects="1")
class Tap
attributes
  turns : Integer init: 0
operations
  open()
    begin
      self.turns := 0;
    end
  PROPERTY
  spun() : Boolean = self.turns = 4
  @tla(step="call")
  turn()
  begin
    self.turns := self.turns + 1
  end
  pre few: self.turns < 2
  @tla(step="call")
  back()
  begin
    self.turns := self.turns - 1
  end
  pre any: self.turns > 0
end
constraints
context Tap inv positive: self.turns >= 0
M
sed 's/PROPERTY/@tla(property="eventually")/' tap.txt > tap-one.use
sed 's/PROPERTY/@tla() @tla(property="eventually")/' tap.txt > tap-name.use
sed 's/PROPERTY/@tla(property="eventually", property="always")/' tap.txt > tap-key.use

# use <name> <args>: runs the shell; <name>.out holds what it printed without the banner, <name>.status its exit status.
use() {
	local name=$1; shift
	java -jar "$USE_HOME/lib/use-gui.jar" -H="$WORK/home" -nogui "$@" < /dev/null 2>&1 | grep -v '^USE version' > "$name.out"
	echo "${PIPESTATUS[0]}" > "$name.status"
}
bad=0
verdict() { if [ -z "$2" ]; then echo "PASS $1"; else echo "FAIL $1 $2"; bad=1; fi; }
first() { diff "$1" "$2" | grep '^[<>]' | head -1; }
printf 'info model\nexit\n' > info.cmd

# A refused model: exactly the expected errors, no command run, exit status 1.
for m in allnames allkeys same keys3; do
	use $m -nr $m.use info.cmd
	d=""
	if ! cmp -s $m.use.errors $m.out; then d="expected $(wc -l < $m.use.errors) errors and nothing else, got $(grep -c 'is repeated' $m.out); first difference: $(first $m.use.errors $m.out)"; fi
	[ "$(cat $m.status)" = 1 ] || d="$d exit status $(cat $m.status), expected 1"
	verdict "refused-$m" "$d"
done
use quiet -q -nr same.use info.cmd
verdict refused-quiet "$([ "$(cat quiet.status)" = 1 ] || echo "exit status $(cat quiet.status), expected 1")"

# `open` of a refused model keeps the loaded model and its object.
printf '!create v : Vessel\nopen same.use\ninfo model\n?v.isUndefined()\nexit\n' > open.cmd
use open -nr plain.use open.cmd
use openq -q -nr plain.use open.cmd
d=""
[ "$(grep -c "same.use:.*Annotation .@note' is repeated" open.out)" = 2 ] || d="no two errors on open;"
grep -q '^model Plain' open.out || d="$d the loaded model is gone;"
grep -q -- '-> false : Boolean' open.out || d="$d the object is gone;"
[ "$(cat openq.status)" = 2 ] || d="$d quiet exit status $(cat openq.status), expected 2"
verdict open-keeps-model "$d"

# Invariants loaded into a running shell.
printf 'constraints -load twice.inv\nconstraints -loaded\nexit\n' > load.cmd
use load -nr plain.use load.cmd
d=""
grep -qxF "twice.inv:2:19: Annotation \`@note' is repeated. An element takes each annotation once." load.out || d="no error;"
grep -q 'inv more' load.out && d="$d the invariant is loaded"
verdict load-refused "$d"
printf 'constraints -load once.inv\nconstraints -loaded\nexit\n' > once.cmd
use once -nr plain.use once.cmd
verdict load-valid "$(grep -q 'inv more' once.out && grep -q '@note(by="ann")' once.out && grep -q '@owner()' once.out || echo 'the valid invariant or an annotation is missing')"

# Models that stay valid. info model prints neither data types nor signals, so their annotations are not counted here.
use distinct -nr distinct.use info.cmd
python3 - > distinct.diff <<'PY'
import re
def anns(t): return sorted((n, tuple(sorted(re.findall(r'(\w+)="([^"]*)"', v)))) for n, v in re.findall(r"@(\w+)\(([^)]*)\)", t))
want, got = anns(open("distinct.use").read()), anns(open("distinct.out").read())
if want != got: print("annotations written", want, "printed", got)
PY
verdict valid-distinct "$(cat distinct.diff; [ "$(cat distinct.status)" = 0 ] || echo "exit status $(cat distinct.status)")"
use allonce -nr allonce.use info.cmd
verdict valid-allonce "$([ "$(cat allonce.status)" = 0 ] && grep -q '^model Tank' allonce.out || echo "the model with every kind annotated once does not load: $(head -1 allonce.out)")"
verdict associationclass-kept "$(grep -B2 '^associationclass Pipe' allonce.out | grep -c '^@note(\|^@owner(' | grep -qx 2 || echo 'info model prints no annotation before associationclass Pipe')"
sed '0,/> info model/d; /objects total in current state/,$d' distinct.out > printed.use
use printed -nr printed.use info.cmd
sed '0,/> info model/d' distinct.out | grep -v '> exit' | sort > a.txt
sed '0,/> info model/d' printed.out | grep -v '> exit' | sort > b.txt
verdict printed-compiles "$([ "$(cat printed.status)" = 0 ] && [ -s a.txt ] && cmp -s a.txt b.txt || echo "the printed model does not compile to the same model: $(head -1 printed.out)")"

# The TLA+ plugin never passes a model whose property was lost.
for m in tap-one tap-name tap-key; do
	printf 'tla -check -tlc %s out-%s\nexit\n' "$TLC" "$m" > $m.cmd
	use $m -q -nr $m.use $m.cmd
done
verdict tla-single "$([ "$(cat tap-one.status)" = 13 ] || echo "exit status $(cat tap-one.status), expected 13 (property violated)")"
for m in tap-name tap-key; do
	d=""
	[ "$(cat $m.status)" = 1 ] || d="exit status $(cat $m.status), expected 1;"
	[ ! -d out-$m ] || d="$d a spec was written"
	verdict "tla-$m" "$d"
done
exit $bad
