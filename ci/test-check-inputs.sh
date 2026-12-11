#!/usr/bin/env bash
# Check that each script reading a jar that the reactor builds, the ModelValidator jar or
# use-gui.jar, refuses when the jar is absent: it exits 2, prints a line that names the jar, writes
# nothing and calls no build tool. Each script runs in an empty folder, with stubs of mvn, mvnw,
# javac and jar first on PATH that log any call.
# Usage: ci/test-check-inputs.sh
# Exits 1 when a script does otherwise, or when no script was checked.
set -uo pipefail
root="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
tmp="$(mktemp -d)"; trap 'rm -rf "$tmp"' EXIT
mkdir -p "$tmp/bin" "$tmp/dir"
for t in mvn mvnw javac jar; do
	printf '#!/bin/sh\necho "%s $*" >>"%s/calls"\nexit 1\n' "$t" "$tmp" >"$tmp/bin/$t"
	chmod +x "$tmp/bin/$t"
done
# verify-tla-plugin-model/ci.sh keeps the argument list that TlaPluginSkillsIT gives every ci.sh,
# so it finds the jar under its own checkout: run a copy in a checkout with no jar.
fake="$tmp/repo/.claude/skills/verify-tla-plugin-model"
mkdir -p "$fake"; cp "$root/.claude/skills/verify-tla-plugin-model/ci.sh" "$fake/"
# drive.sh and prove.sh find use-gui.jar under their own checkout, so they run as copies too. The USE
# home is a stub, so that ci/journeys/use-home.sh downloads nothing.
use="$tmp/repo/.claude/skills/verify-use"
mkdir -p "$use/scripts" "$use/journeys/label" "$tmp/repo/ci/journeys" "$tmp/home/etc"
cp "$root/.claude/skills/verify-use/scripts/drive.sh" "$root/.claude/skills/verify-use/scripts/prove.sh" "$use/scripts/"
cp "$root/ci/journeys/use-home.sh" "$tmp/repo/ci/journeys/"
# plugins/TlaPlugin/gate.sh reads target/classes next to itself: run a copy with no target/.
mkdir -p "$tmp/repo/plugins/TlaPlugin"; cp "$root/plugins/TlaPlugin/gate.sh" "$tmp/repo/plugins/TlaPlugin/"
touch "$tmp/home/etc/use.properties"
d="$tmp/dir"; jar="$tmp/none/ModelValidatorPlugin.jar"
fail=0; n=0
check() { # name, expected line, command...
	local name="$1" want="$2" status; shift 2
	n=$((n + 1)); rm -rf "$tmp/run" "$tmp/calls"; mkdir -p "$tmp/run"
	(cd "$tmp/run" && PATH="$tmp/bin:$PATH" "$@") >"$tmp/out" 2>&1; status=$?
	if [ "$status" -ne 2 ] || ! grep -qxF "$want" "$tmp/out"; then
		echo "FAIL $name: exit $status, expected 2 and \"$want\""; sed -n '1,5p' "$tmp/out"; fail=1
	elif [ -e "$tmp/calls" ]; then
		echo "FAIL $name: called a build tool: $(cat "$tmp/calls")"; fail=1
	elif [ -n "$(find "$tmp/run" -mindepth 1 | sed -n 1p)" ]; then
		echo "FAIL $name: wrote $(find "$tmp/run" -mindepth 1 | sed -n 1p)"; fail=1
	else
		echo "PASS $name"
	fi
}
check translation-oracle "missing input: $jar" "$root/ci/translation-oracle/run.sh" "$d" "$jar" "$d" out
check gate "missing input: $jar" "$root/ci/gate.sh" "$d" "$jar" "$d" "$d" out
check setup "missing input: $jar" "$root/.claude/skills/verify-modelvalidator/scripts/setup.sh" "$d" "$jar" work
check verify-tla-plugin-model "missing input: $tmp/repo/plugins/ModelValidator/target/ModelValidatorPlugin.jar" \
	"$fake/ci.sh" "$d" "$d/TlaPlugin.jar" "$d/tla2tools.jar" work
check tla-gate "missing input: $tmp/repo/plugins/TlaPlugin/target/classes" \
	"$tmp/repo/plugins/TlaPlugin/gate.sh" "$d" work
# Every other ci.sh of a verify-tla-plugin* skill refuses a missing plugin jar. The glob checks a new
# skill with no list to update.
for ci in "$root"/.claude/skills/verify-tla-plugin*/ci.sh; do
	s=$(basename "$(dirname "$ci")")
	[ "$s" = verify-tla-plugin-model ] && continue
	check "$s" "missing input: $d/TlaPlugin.jar" "$ci" "$d" "$d/TlaPlugin.jar" "$d/tla2tools.jar" work
done
gui="$tmp/repo/use-gui/target/use-gui.jar"
check drive "no $gui; build first (see SKILL.md, Launch)" \
	env USE_HOME="$tmp/home" "$use/scripts/drive.sh" "$use/journeys/label" "$tmp/evidence/drive"
check prove "no $gui; build first (see SKILL.md, Launch)" \
	env USE_HOME="$tmp/home" "$use/scripts/prove.sh" "$tmp/evidence/prove"
check drive-home "missing input: $tmp/nohome/etc/use.properties" \
	env USE_HOME="$tmp/nohome" "$use/scripts/drive.sh" "$use/journeys/label" "$tmp/evidence/drive-home"
for py in verify-label-transparency/label_transparency.py verify-assert-transparency/assert_transparency.py \
	verify-powerset/powerset_check.py verify-map/map_check.py verify-constants/constants_check.py \
	verify-goto/goto_check.py verify-await/await_check.py verify-process/process_check.py; do
	check "${py%%/*}" "missing input: $tmp/none/use-gui.jar" python3 -I "$root/.claude/skills/$py" check \
		--jar "$tmp/none/use-gui.jar" --use-home "$tmp/home"
done
# check-failsafe-reports.sh: a module that declares Failsafe and has no *IT.java class must still
# write a report with a test.
fs="$tmp/failsafe"; mkdir -p "$fs/m"
git -C "$fs" init -q
printf '<project xmlns="http://maven.apache.org/POM/4.0.0"><artifactId>m</artifactId><build><plugins><plugin><artifactId>maven-failsafe-plugin</artifactId></plugin></plugins></build></project>\n' >"$fs/m/pom.xml"
git -C "$fs" add m/pom.xml
printf '[INFO] Reactor Build Order:\n[INFO] \n[INFO] m                                                  [jar]\n' >"$tmp/maven.log"
if (cd "$fs" && bash "$root/ci/check-failsafe-reports.sh" "$tmp/maven.log") >"$tmp/out" 2>&1 \
	|| ! grep -qF "m declares maven-failsafe-plugin or failsafe.required in its pom.xml and no" "$tmp/out"; then
	echo "FAIL check-failsafe-reports: accepted a Failsafe module with no report"; sed -n '1,5p' "$tmp/out"; fail=1
fi
mkdir -p "$fs/m/target/failsafe-reports"; printf '<testsuite tests="1"/>\n' >"$fs/m/target/failsafe-reports/TEST-a.xml"
if ! (cd "$fs" && bash "$root/ci/check-failsafe-reports.sh" "$tmp/maven.log") >"$tmp/out" 2>&1; then
	echo "FAIL check-failsafe-reports: refused a Failsafe module with one test"; sed -n '1,5p' "$tmp/out"; fail=1
fi
# verify-tla-plugin/ci.sh creates its work folder: run a copy, with a doctor stub, on a folder that
# does not exist yet.
tp="$tmp/repo/.claude/skills/verify-tla-plugin"
mkdir -p "$tp/scripts"; cp "$root/.claude/skills/verify-tla-plugin/ci.sh" "$tp/"
printf '#!/bin/sh\necho doctor ran\nexit 1\n' >"$tp/scripts/doctor.sh"; chmod +x "$tp/scripts/doctor.sh"
touch "$tmp/stub.jar"
"$tp/ci.sh" "$tmp/home" "$tmp/stub.jar" "$tmp/stub.jar" "$tmp/new/work" >"$tmp/out" 2>&1
if ! grep -qxF "doctor ran" "$tmp/out"; then
	echo "FAIL verify-tla-plugin ci.sh: did not run the doctor in a new work folder"; sed -n '1,5p' "$tmp/out"; fail=1
fi
# The verify-tla-plugin doctor accepts a relative USE home although it runs java from a probe folder.
# A java stub answers as USE 7.5.0 with the plugin only when the jar it is given exists there.
jb="$tmp/javabin"; rel="$tmp/rel"
mkdir -p "$jb" "$rel/use/lib" "$rel/use/etc"
touch "$rel/use/lib/use-gui.jar" "$rel/use/lib/use-core-7.5.0.jar" "$rel/use/etc/use.properties"
cat >"$jb/java" <<'EOF'
#!/bin/sh
# It reads its stdin as USE does, so that the doctor's printf into it gets no SIGPIPE.
# It skips the -D options that come before -jar.
while [ "$#" -gt 0 ] && [ "$1" != -jar ]; do shift; done
if [ "${1:-}" = -jar ]; then cat >/dev/null; [ -f "$2" ] && printf 'USE version 7.5.0\ntla: TLA_USAGE\n'; else echo "java.specification.version = 21"; fi
EOF
chmod +x "$jb/java"
python3 -I -c 'import sys, zipfile; z = zipfile.ZipFile(sys.argv[1], "w"); [z.writestr(n, "") for n in sys.argv[2:]]; z.close()' \
	"$rel/TlaPlugin.jar" useplugin.xml org/tzi/use/tla/shell/TlaCommand.class
(cd "$rel" && PATH="$jb:$PATH" "$root/.claude/skills/verify-tla-plugin/scripts/doctor.sh" use TlaPlugin.jar) >"$tmp/out" 2>&1
if ! grep -qxF "doctor: USE 7.5.0 loads the plugin's tla command ok" "$tmp/out"; then
	echo "FAIL verify-tla-plugin doctor: refused a relative USE home"; sed -n '1,9p' "$tmp/out"; fail=1
fi
# A usage text that a script prints with sed -n 'A,Bp' "$0" holds only comment lines. A range that
# drifts past the header prints a line of code. git grep finds a new script with no list to update.
usage="sed -n '[0-9]+,[0-9]+p' \"\\\$0\""; u=0
while IFS= read -r f; do
	while IFS= read -r r; do
		u=$((u + 1)); code="$(sed -n "${r}p" "$root/$f" | grep -vm1 '^#')"
		[ -z "$code" ] || { echo "FAIL usage of $f: lines $r include $code"; fail=1; }
	done < <(grep -oE "$usage" "$root/$f" | grep -oE '[0-9]+,[0-9]+')
done < <(git -C "$root" grep -lE "$usage" -- '*.sh')
[ "$u" -gt 0 ] || { echo "FAIL no usage text checked"; fail=1; }
# The drive.sh and judge.sh of verify-modelvalidator: no private USE, and an unknown judge option.
mkdir -p "$tmp/mv-evidence"; echo 0 >"$tmp/mv-evidence/status"; touch "$tmp/mv-evidence/transcript.txt"
mv="$root/.claude/skills/verify-modelvalidator/scripts"
check mv-drive "missing input: $d/use/lib/use-gui.jar" "$mv/drive.sh" "$d" "$d/model.use" "$d/journey.cmd" evidence
check mv-judge "unknown option --bogus" "$mv/judge.sh" "$tmp/mv-evidence" --bogus x
# The ModelValidator oracle: a bounds.sh mode it does not know, and run.sh with no distribution.
check oracle-bounds "# Usage: ci/oracle/bounds.sh queries <properties file> <model output>" \
	"$root/ci/oracle/bounds.sh" bogus "$d/props" "$d/out"
mkdir -p "$tmp/mv-jars"; touch "$tmp/mv-jars/ModelValidatorPlugin.jar"
check oracle-run "missing input: $d/lib/use-gui.jar" "$root/ci/oracle/run.sh" "$d" "$tmp/mv-jars" "$d" out
# The checks of the binary zip, which holds both plugin jars, refuse a missing zip.
zip="$tmp/none/use-7.5.0-use-bin.zip"
check check-plugins "missing input: $zip" "$root/use-assembly/check-plugins.sh" "$zip"
check check-jar-source "missing input: $zip" "$root/ci/check-jar-source.sh" "$zip"
[ "$n" -gt 0 ] || { echo "FAIL no script checked"; fail=1; }
[ "$fail" -eq 0 ] && echo "all $n scripts refuse a missing jar"
exit "$fail"
