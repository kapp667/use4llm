#!/usr/bin/env bash
# Builds a broken variant of the plugin jar, to show that a check can fail.
# Usage: make-broken-jar.sh <USE home> <plugin jar> <out jar> [unchanged|else|overwrite|assertmsg|dropaction|noinitial|verdictpass|notimeout|nogenerated|nousagedelete|partialzero|noemptyslice|prefixlabel|argkeep|nostepkeys|onlypluginerror]
#   else: an emitter whose if lowering always takes the else branch. The module parses and TLC runs.
#   unchanged (default): an emitter that drops UNCHANGED.
#   overwrite: a writer that overwrites a hand-written spec instead of refusing.
#   assertmsg: an emitter whose guard on an undefined value stops TLC with an Assert, with a message of its own, where
#     USE fails with an error and the correct spec has no successor (#241).
#   dropaction: a reporter whose scope line drops the last action of Next (claim n-3 of U14).
#   noinitial: a command that does not refuse a run whose distinct states are its initial states (claim n-4 of U14).
#   verdictpass: a writer whose verdict file records an outcome with a TLC status (10 to 14) as a pass with status 0
#     (claim n-6 of U15).
#   notimeout: a runner that waits for TLC with no bound, as TlcRunner did before U15, so a run with no bound never
#     ends (claim n-7 of U15).
#   nogenerated: a command that leaves the outcome of a run without -check at internal_error, as before #270, so the
#     verdict file of a run that only wrote the spec says internal_error with status 2.
#   nousagedelete: a command whose usage error deletes no verdict file, as before spec 15c, so a pass file of an
#     earlier run stays next to a run that exits 4.
#   partialzero: a reporter that gives status 0 to a partial pass, so a CI job reads a run that left an element out as a
#     pass (claim n-10 of U16).
#   noemptyslice: a slicer that lets a slice with no class through to the planner, which throws, as the head did before
#     U16 for a model with no class, so the run ends with INTERNAL_ERROR and status 2 (claim n-11 of U16).
#   prefixlabel: a run scope that matches an edge label to an action by its name or by its name followed by an
#     underscore, as before U16 round 3, so an action whose name starts another's counts as fired (claim C16d-1).
#   argkeep: a runner that keeps the arguments in the label of each edge, as before U16 round 5, so the label
#     Buf_consume_Turn(1) of a call record matches no key of the action sources (claim C16e-1).
#   nostepkeys: an emitter that puts no step operator of a call record or process in the action sources, as before U16
#     round 5, so the label of a call record's edge matches no key (claim C16e-1).
#   onlypluginerror: a command that catches only PluginError, as before #275, so any other throwable leaves the run
#     with no outcome, no verdict file and status 0.
# The checkout stays unchanged: the patched class is compiled in a scratch folder and replaces the class in a copy of the jar.
set -euo pipefail
if [ "$#" -lt 3 ] || [ "$#" -gt 4 ]; then
	echo "usage: make-broken-jar.sh <USE home> <plugin jar> <out jar> [unchanged|else|overwrite|assertmsg|dropaction|noinitial|verdictpass|notimeout|nogenerated|nousagedelete|partialzero|noemptyslice|prefixlabel|argkeep|nostepkeys|onlypluginerror]" >&2
	exit 2
fi
use_home=$(cd "$1" && pwd)
jar=$(cd "$(dirname "$2")" && pwd)/$(basename "$2")
out=$(mkdir -p "$(dirname "$3")" && cd "$(dirname "$3")" && pwd)/$(basename "$3")
variant=${4:-unchanged}
repo=$(cd "$(dirname "$0")/../../.." && pwd)
case "$variant" in
unchanged)
	rel=core/Emitter.java
	edit='s/if (!rest.isEmpty()) {/if (false) {/'
	;;
else)
	rel=core/Emitter.java
	edit='s/String cond = truth(f.cond(), st);/String cond = "FALSE";/'
	;;
assertmsg)
	rel=core/Emitter.java
	edit='s/tests.add("((" + ex(x, st) + ") # Undef)");/tests.add("Assert(((" + ex(x, st) + ") # Undef), \\"a different message\\")");/'
	;;
dropaction)
	rel=shell/Reporter.java
	edit='s/System.out.println("tla: scope actions=" + names(actions)/System.out.println("tla: scope actions=" + names(actions.subList(0, Math.max(0, actions.size() - 1)))/'
	;;
noinitial)
	rel=shell/TlaCommand.java
	edit='s/if (done.distinct() == done.initial()) {/if (false) {/'
	;;
verdictpass)
	rel=store/SpecWriter.java
	edit='s/quote(v.outcome().json())/quote(v.outcome().status() >= 10 ? "pass" : v.outcome().json())/;s/append(v.outcome().status());/append(v.outcome().status() >= 10 ? 0 : v.outcome().status());/'
	;;
notimeout)
	rel=tlc/TlcRunner.java
	edit='s/if (!process.waitFor(options.timeoutSeconds(), TimeUnit.SECONDS)) {/if (process.waitFor() < 0) {/'
	;;
nogenerated)
	rel=shell/TlaCommand.java
	edit='/outcome = VerdictOutcome.GENERATED;/d'
	;;
nousagedelete)
	rel=shell/TlaCommand.java
	edit='s/for (Path folder : Args.folders(cmd.getCmdArgumentList())) {/for (Path folder : List.<Path>of()) {/'
	;;
partialzero)
	rel=shell/Reporter.java
	edit='s/names(left), VerdictOutcome.PARTIAL_PASS.status());/names(left), 0);/'
	;;
prefixlabel)
	rel=api/RunScope.java
	edit='s/edges.keySet().stream().map(spec.sources()::get).forEach(labelled::add);/spec.actions().stream().filter(a -> edges.keySet().stream().anyMatch(l -> l.equals(a) || l.startsWith(a + "_"))).map(spec.sources()::get).forEach(labelled::add);/'
	;;
argkeep)
	rel=tlc/TlcRunner.java
	edit='s/args < 0 ? action : action.substring(0, args)/action/'
	;;
nostepkeys)
	rel=core/Emitter.java
	edit='/sources.put(n, [pr].op());/d'
	;;
noemptyslice)
	rel=read/slice/Slicer.java
	edit='s/if (pools.isEmpty()) {/if (false) {/'
	;;
onlypluginerror)
	rel=shell/TlaCommand.java
	edit='s/} catch (Throwable e) {/} catch (PluginError e) {/'
	;;
overwrite)
	rel=store/SpecWriter.java
	edit='s/if (!generated(target)) {/if (false) {/'
	;;
*)
	echo "unknown variant: $variant" >&2
	exit 2
	;;
esac
src=$repo/plugins/TlaPlugin/src/main/java/org/tzi/use/tla/$rel
scratch=$(mktemp -d)
trap 'rm -rf "$scratch"' EXIT
mkdir -p "$scratch/src/$(dirname "$rel")" "$scratch/classes"
patched=$scratch/src/$rel
sed "$edit" "$src" >"$patched"
if cmp -s "$src" "$patched"; then
	echo "the line to break is gone from $rel: update this script" >&2
	exit 1
fi
cls="$jar:$(find "$use_home"/lib -maxdepth 1 -name "*.jar" | tr "\n" ":")"
javac -nowarn -proc:none -cp "$cls" -d "$scratch/classes" "$patched"
cp "$jar" "$out"
(cd "$scratch/classes" && jar uf "$out" org)
echo "broken jar ($variant): $out"
