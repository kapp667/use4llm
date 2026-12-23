#!/usr/bin/env bash
# The live check of issue 335: a model whose import has a compile error does not load, and a model whose imports
# compile loads as before. Drives the real USE shell on models written here. Prints one line per claim, PASS <id> or
# FAIL <id> <what differs>, and exits 1 when a claim fails. Each run works in a new folder under <work dir> and
# deletes nothing.
# Public journey: .claude/skills/verify-use/journeys/import-error
# Usage: live-check.sh <USE home> <work dir>
set -uo pipefail
unset JAVA_TOOL_OPTIONS _JAVA_OPTIONS
if [ "$#" -ne 2 ]; then echo "usage: live-check.sh <USE home> <work dir>" >&2; exit 2; fi
USE_HOME=$(cd "$1" && pwd) || exit 2
[ -f "$USE_HOME/lib/use-gui.jar" ] || { echo "no lib/use-gui.jar in $USE_HOME" >&2; exit 2; }
mkdir -p "$2" && WORK=$(mktemp -d "$(cd "$2" && pwd)/live.XXXXXX") || exit 2
cd "$WORK" || exit 2
bad=0 runs=0

# put <file>: writes stdin there
put() { mkdir -p "$(dirname "$1")"; cat >"$1"; }
# unit <file> <model> <class> [import line...]: a model with one empty class
unit() { local f=$1 m=$2 c=$3; shift 3; { [ "$#" -eq 0 ] || printf '%s\n' "$@"; printf 'model %s\nclass %s\nend\n' "$m" "$c"; } | put "$f"; }
# use <args>: runs USE, puts what it printed in $out with the work folder as <W>, and its exit status in $st
use() {
  runs=$((runs + 1))
  timeout 60 java -Djava.awt.headless=true -Djava.util.prefs.userRoot="$WORK/prefs" -jar "$USE_HOME/lib/use-gui.jar" \
    -H="$USE_HOME" -nogui -nr "$@" </dev/null >"out.$runs" 2>&1
  st=$?
  out=$(grep -v '^USE version' "out.$runs" | sed "s|$WORK|<W>|g")
}
# claim <id> <status> <output>: compares both with the last run
claim() {
  local d=""
  [ "$st" = "$2" ] || d="status $st, want $2; "
  [ "$out" = "$3" ] || d+="output differs: $(diff <(printf '%s\n' "$3") <(printf '%s\n' "$out") | grep '^[<>]' | head -4 | tr '\n' '|')"
  if [ -z "$d" ]; then echo "PASS $1"; else echo "FAIL $1 $d"; bad=1; fi
}
no() { echo "$1: Could not import model at specified file path: $2. The imported model has errors."; }

put quit.cmd <<<'exit'
put info.cmd <<<$'?Pump.allInstances()\nexit'
info=$'info.cmd> ?Pump.allInstances()\n-> Set{} : Set(OclVoid)\ninfo.cmd> exit'
put lib/faulty.use <<<$'model Faulty\nclass Valve\nattributes\n  size : Bore\n  kind : Alloy\nend'
faulty=$'<W>/lib/faulty.use:4:9: Expected type name, found `Bore\'.\n<W>/lib/faulty.use:5:9: Expected type name, found `Alloy\'.'

# A semantic error in the imported file, loud, quiet and with a wildcard
unit sem.use Sem Pump 'import Valve from "lib/faulty.use"'
use sem.use info.cmd; claim semantic 1 "$faulty"$'\n'"$(no sem.use:2:6 lib/faulty.use)"
use -q sem.use info.cmd; claim semantic-quiet 1 ""
use -c sem.use; claim compile-only 1 "$faulty"$'\n'"$(no sem.use:2:6 lib/faulty.use)"
unit wild.use Wild Pump 'import * from "lib/faulty"'
use wild.use info.cmd; claim wildcard 1 "$faulty"$'\n'"$(no wild.use:2:6 lib/faulty)"

# A syntax error
put lib/syntax.use <<<$'model Syntax\nclass Valve\nattributes\n  size Integer\nend'
unit syn.use Syn Pump 'import Valve from "lib/syntax.use"'
use syn.use info.cmd; claim syntax 1 $'<W>/lib/syntax.use:line 4:7 missing : at \'Integer\'\n'"$(no syn.use:2:6 lib/syntax.use)"

# Three levels, and the importing model has an error of its own
unit lib/mid.use Mid Hose 'import Valve from "faulty.use"'
put deep.use <<<$'import Hose from "lib/mid.use"\nmodel Deep\nclass Pump\nattributes\n  hose : Hose\nend'
use deep.use info.cmd
claim nested 1 "$faulty"$'\n'"$(no '<W>/lib/mid.use:2:6' faulty.use)"$'\n'"$(no deep.use:2:6 lib/mid.use)"$'\ndeep.use:5:9: Expected type name, found `Hose\'.'

# Two imports that reach one broken file: its errors come once, and no cycle is reported
unit lib/mid2.use Mid2 Seal 'import Valve from "faulty.use"'
unit two.use Two Pump 'import Hose from "lib/mid.use"' 'import Seal from "lib/mid2.use"'
use two.use info.cmd
two="$faulty"$'\n'"$(no '<W>/lib/mid.use:2:6' faulty.use)"$'\n'
claim shared-direct 1 "$two$(no two.use:3:6 lib/mid.use)"$'\n'"$(no '<W>/lib/mid2.use:2:6' faulty.use)"$'\n'"$(no two.use:3:6 lib/mid2.use)"
unit lib/top.use Top Rig 'import Hose from "mid.use"' 'import Seal from "mid2.use"'
unit below.use Below Pump 'import Rig from "lib/top.use"'
use below.use info.cmd
claim shared-below 1 "$two$(no '<W>/lib/top.use:3:6' mid.use)"$'\n'"$(no '<W>/lib/mid2.use:2:6' faulty.use)"$'\n'"$(no '<W>/lib/top.use:3:6' mid2.use)"$'\n'"$(no below.use:2:6 lib/top.use)"

# Cycles
unit c1.use C1 Pump 'import Cog from "c2.use"'
unit c2.use C2 Cog 'import Pump from "c1.use"'
use c1.use info.cmd; claim cycle-two 1 $'Cycle detected in model imports for model C2.\n'"$(no c1.use:2:6 c2.use)"
unit d1.use D1 Pump 'import Cog from "d2.use"'
unit d2.use D2 Cog 'import Cam from "d3.use"'
unit d3.use D3 Cam 'import Pump from "d1.use"'
use -q d1.use info.cmd; claim cycle-three-quiet 1 ""
use d1.use info.cmd
claim cycle-three 1 $'Cycle detected in model imports for model D3.\n'"$(no '<W>/d2.use:2:6' d3.use)"$'\n'"$(no d1.use:2:6 d2.use)"
unit s2.use S2 Cog 'import Cog from "s2.use"'
unit s1.use S1 Pump 'import Cog from "s2.use"'
use s1.use info.cmd; claim cycle-self-below 1 $'Cycle detected in model imports for model S2.\n'"$(no s1.use:2:6 s2.use)"

# A folder, a missing file and a missing element, one level down
mkdir lib/folder.use
unit f1.use F1 Pump 'import Cog from "lib/folder.use"'
use f1.use info.cmd; claim folder 1 $'Is a directory\n'"$(no f1.use:2:6 lib/folder.use)"
unit lib/gone.use Gone Cog 'import Cam from "nowhere.use"'
unit m1.use M1 Pump 'import Cog from "lib/gone.use"'
use m1.use info.cmd
claim missing-below 1 $'<W>/lib/gone.use:2:6: Could not import model at specified file path: nowhere.use.\n'"$(no m1.use:2:6 lib/gone.use)"
unit lib/fine.use Fine Bolt
unit lib/wants.use Wants Cog 'import Nut from "fine.use"'
unit e1.use E1 Pump 'import Cog from "lib/wants.use"'
use e1.use info.cmd
claim element-below 1 $'Could not find element for imported symbol: Nut in model Fine.\n'"$(no e1.use:2:6 lib/wants.use)"

# `open` in the shell keeps the model that was loaded
unit old.use Old Pump
put open.cmd <<<$'!create p : Pump\nopen -q sem.use\n?Pump.allInstances()\nexit'
use old.use open.cmd
claim open-keeps 0 $'open.cmd> !create p : Pump\nopen.cmd> open -q sem.use\ncompiling specification...\n'"$faulty"$'\n'"$(no '<W>/sem.use:2:6' lib/faulty.use)"$'\ndone\nopen.cmd> ?Pump.allInstances()\n-> Set{p} : Set(Pump)\nopen.cmd> exit'
use -q old.use open.cmd; claim open-quiet 2 ""

# Nine files that all import each other end at once
names="n0 n1 n2 n3 n4 n5 n6 n7 n8"
for n in $names; do
  imps=(); for o in $names; do [ "$o" = "$n" ] || imps+=("import T$o from \"$o.use\""); done
  unit "clique/$n.use" "$n" "T$n" "${imps[@]}"
done
use clique/n0.use info.cmd
if [ "$st" = 1 ] && [ "$(wc -l <"out.$runs")" -lt 300 ]; then echo "PASS clique"
else echo "FAIL clique status $st, want 1, with $(wc -l <"out.$runs") lines, want fewer than 300"; bad=1; fi

# Models that must stay valid
unit v1.use V1 Pump 'import Bolt from "lib/fine.use"'
use v1.use info.cmd; claim valid-one 0 "$info"
use -q v1.use quit.cmd; claim valid-one-quiet 0 ""
put lib/date.use <<<$'model Date\ndataType Day\noperations\n  Day(n : Integer)\nend'
for x in Left Right; do
  put "lib/$x.use" <<<$'import Day from "date.use"\nmodel '"$x"$'\nclass C'"$x"$'\nattributes\n  day : Day\nend'
done
unit v2.use V2 Pump 'import CLeft from "lib/Left.use"' 'import CRight from "lib/Right.use"'
put dia.cmd <<<$'!create l : CLeft\n!create r : CRight\n!l.day := Date#Day(7)\n!r.day := Date#Day(7)\n?l.day = r.day\nexit'
use v2.use dia.cmd
claim valid-diamond 0 $'dia.cmd> !create l : CLeft\ndia.cmd> !create r : CRight\ndia.cmd> !l.day := Date#Day(7)\ndia.cmd> !r.day := Date#Day(7)\ndia.cmd> ?l.day = r.day\n-> true : Boolean\ndia.cmd> exit'
for x in Left Right; do
  put "lib/own$x.use" <<<$'import Bolt from "fine.use"\nmodel Own'"$x"$'\nclass C'"$x"$'\nend\nassociation A'"$x"$' between\n  C'"$x"$'[*] role holder\n  Bolt[*] role bolt\nend'
done
unit v3.use V3 Pump 'import CLeft from "lib/ownLeft.use"' 'import CRight from "lib/ownRight.use"'
use v3.use info.cmd; claim valid-same-role 0 "$info"
put lib/warn.use <<<$'model Warn\nclass Bolt\nattributes\n  s : Set(Integer)\nconstraints\n  inv odd: self.s->includes(\'x\')\nend'
unit v4.use V4 Pump 'import Bolt from "lib/warn.use"'
use v4.use info.cmd
claim valid-warning 0 $'Warning: Expression `self.s->includes(\'x\')\' will always evaluate to false, \nbecause the element type `Integer\' and the parameter type `String\' are unrelated.\nYou can change this check using the -extendedTypeSystemChecks switch.\n'"$info"
# Two files hold a model of the same name, and one of them is imported twice below the top
unit twin/a.use Twin TA
unit twin/b.use Twin TB
unit lib/useA.use UseA UA 'import TA from "../twin/a.use"'
unit lib/useB.use UseB UB 'import TB from "../twin/b.use"'
unit lib/useC.use UseC UC 'import UB from "useB.use"' 'import TB from "../twin/b.use"'
unit lib/all.use All UAll 'import UA from "useA.use"' 'import UC from "useC.use"'
unit v5.use V5 Pump 'import UAll from "lib/all.use"'
use v5.use info.cmd; claim valid-same-model-name 0 "$info"
exit $bad
