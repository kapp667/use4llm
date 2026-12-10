#!/usr/bin/env bash
# The gate of the TLA+ plugin. Usage: gate.sh <USE home> <tla2tools.jar> <work dir>
# The USE home holds lib/use-gui.jar and lib/use-core-*.jar of the fork's TLA+ build, with etc/ and oclextensions/.
# Prints one line per passing step, then the claims line. Exit 0 only when the claims line is the pass line.
set -euo pipefail

if [ "$#" -ne 3 ]; then
	echo "usage: gate.sh <USE home> <tla2tools.jar> <work dir>" >&2
	exit 2
fi
USE_HOME=$(cd "$1" && pwd)
TLC_JAR=$(cd "$(dirname "$2")" && pwd)/$(basename "$2")
WORK=$(mkdir -p "$3" && cd "$3" && pwd)
HERE=$(cd "$(dirname "$0")" && pwd)
REPO=$(cd "$HERE/../.." && pwd)
PASS_LINE="claims live=14 pending=62 failed=0 surviving-mutants=0"
mkdir -p "$WORK/libs"

step_ok() { echo "gate: $1 ok"; }
step_failed() {
	echo "gate: $1 FAILED" >&2
	exit 1
}

# Downloads a URL to a file, retrying with a pause when Maven Central answers 429.
fetch() {
	local url=$1 out=$2 tries=0
	until curl -fsSL -o "$out" "$url"; do
		tries=$((tries + 1))
		if [ "$tries" -ge 6 ]; then
			return 1
		fi
		sleep $((tries * 20))
	done
}

# Step 1: fetch and check the jars of libs.tsv.
while IFS=$'\t' read -r name url sha; do
	[ "$name" = "name" ] && continue
	if [ "$sha" = "UNPINNED" ]; then
		echo "gate: fetch $name has no pinned sha256 in libs.tsv" >&2
		step_failed fetch
	fi
	if [ ! -f "$WORK/libs/$name" ] || [ "$(sha256sum "$WORK/libs/$name" | cut -c1-64)" != "$sha" ]; then
		fetch "$url" "$WORK/libs/$name" || step_failed fetch
	fi
	if [ "$(sha256sum "$WORK/libs/$name" | cut -c1-64)" != "$sha" ]; then
		echo "gate: $name has sha256 $(sha256sum "$WORK/libs/$name" | cut -c1-64), expected $sha" >&2
		step_failed fetch
	fi
done < "$HERE/libs.tsv"
step_ok fetch

LIB="$WORK/libs"
ARCH="$LIB/archunit-1.3.0.jar"
SLF4J="$LIB/slf4j-api-2.0.12.jar"
CONSOLE="$LIB/junit-platform-console-standalone-1.11.4.jar"
# The with-dependencies jar of Error Prone 2.41.0 lacks the dataflow classes of its parent pom (measured: NoClassDefFoundError).
ERRORPRONE="$LIB/error_prone_core-2.41.0-with-dependencies.jar:$LIB/dataflow-errorprone-3.41.0-eisop1.jar"
# R15 and R15b: a dropped result of a plugin method and an unused local are errors. One argument, shared by the main
# compile and the planted-errorprone step.
ERRORPRONE_PLUGIN='-Xplugin:ErrorProne -XepOpt:CheckReturnValue:Packages=org.tzi.use.tla -Xep:CheckReturnValue:ERROR -Xep:UnusedVariable:ERROR'
USE_CORE=$(ls "$USE_HOME"/lib/use-core-*.jar | head -1)
USE_GUI="$USE_HOME/lib/use-gui.jar"
USE_CP="$USE_CORE:$USE_GUI"
EXPORTS=(
	-J--add-exports=jdk.compiler/com.sun.tools.javac.api=ALL-UNNAMED
	-J--add-exports=jdk.compiler/com.sun.tools.javac.code=ALL-UNNAMED
	-J--add-exports=jdk.compiler/com.sun.tools.javac.comp=ALL-UNNAMED
	-J--add-exports=jdk.compiler/com.sun.tools.javac.file=ALL-UNNAMED
	-J--add-exports=jdk.compiler/com.sun.tools.javac.main=ALL-UNNAMED
	-J--add-exports=jdk.compiler/com.sun.tools.javac.model=ALL-UNNAMED
	-J--add-exports=jdk.compiler/com.sun.tools.javac.parser=ALL-UNNAMED
	-J--add-exports=jdk.compiler/com.sun.tools.javac.processing=ALL-UNNAMED
	-J--add-exports=jdk.compiler/com.sun.tools.javac.tree=ALL-UNNAMED
	-J--add-exports=jdk.compiler/com.sun.tools.javac.util=ALL-UNNAMED
)

# Step 2: the main compile, with javac's strict warnings and Error Prone.
rm -rf "$WORK/main" && mkdir -p "$WORK/main"
find "$HERE/src/main/java" -name '*.java' > "$WORK/main-sources.txt"
if ! javac --release 21 -encoding UTF-8 -Xlint:all -Werror \
	-XDcompilePolicy=simple --should-stop=ifError=FLOW \
	-processorpath "$ERRORPRONE" "$ERRORPRONE_PLUGIN" "${EXPORTS[@]}" \
	-cp "$USE_CP" -d "$WORK/main" "@$WORK/main-sources.txt"; then
	step_failed main-compile
fi
step_ok main-compile

# Step 2b: Checkstyle, one module: no @SuppressWarnings in the main sources.
if ! java -jar "$LIB/checkstyle-10.21.1-all.jar" -c "$HERE/checkstyle.xml" "$HERE/src/main/java"; then
	step_failed checkstyle
fi
step_ok checkstyle

# Step 3: the test compile. Test code never goes into the plugin jar.
rm -rf "$WORK/test" && mkdir -p "$WORK/test"
find "$HERE/src/test/java" "$HERE/src/test/fixtures/java" -name '*.java' > "$WORK/test-sources.txt"
if ! javac --release 21 -encoding UTF-8 -proc:none -cp "$WORK/main:$USE_CP:$ARCH:$CONSOLE" \
	-d "$WORK/test" "@$WORK/test-sources.txt"; then
	step_failed test-compile
fi
step_ok test-compile

# Step 3b: drift. Regenerate each file of the self-model into a scratch folder and compare bytes with the committed file.
GENERATED_FILES=(
	src/test/resources/components.tsv
	src/test/resources/arch-rules.tsv
	src/test/resources/port-signatures.tsv
	src/main/java/org/tzi/use/tla/api/RefusalCode.java
	src/test/resources/effects.tsv
	src/test/resources/entries.tsv
	useplugin.xml
)
rm -rf "$WORK/generated" && mkdir -p "$WORK/generated"
generate_status=0
java -cp "$WORK/test:$WORK/main:$USE_CP" org.tzi.use.tla.model.SelfModelGenerator \
	"$USE_HOME" "$HERE/model" "$WORK/generated" || generate_status=$?
if [ "$generate_status" -eq 1 ]; then
	step_failed generate
fi
drift=0
for f in "${GENERATED_FILES[@]}"; do
	if [ ! -f "$HERE/$f" ] || ! cmp -s "$WORK/generated/$f" "$HERE/$f"; then
		echo "gate: drift plugins/TlaPlugin/$f differs from the file generated from plugins/TlaPlugin/model/tla-plugin.use; regenerate it with SelfModelGenerator and commit it" >&2
		drift=1
	fi
done
if [ "$drift" -ne 0 ] || [ "$generate_status" -ne 0 ]; then
	step_failed drift
fi
step_ok drift

MAIN_CLASS=$(awk -F'\t' '$2 == "org.tzi.use.runtime.IPlugin" { print $1 }' "$HERE/src/test/resources/entries.tsv")
# Step 4: the plugin jar. Its manifest names the plugin main class, which USE's runtime loads.
(cd "$WORK/main" && cp "$HERE/useplugin.xml" . && jar cfe "$WORK/TlaPlugin.jar" "$MAIN_CLASS" -C "$WORK/main" .)
step_ok jar

# Step 5: JUnit. The system properties name the USE home, the jars and the handover that the tests read.
if ! (cd "$HERE" && java -Dtla.use.home="$USE_HOME" -Dtla.plugin.jar="$WORK/TlaPlugin.jar" \
	-Dtla.tlc.jar="$TLC_JAR" -Dtla.work="$WORK" -Dtla.handover="$REPO/p2p/tla-plugin/handover" \
	-Dtla.plan="$REPO/p2p/tla-plugin/plan.md" \
	-jar "$CONSOLE" execute --disable-banner --details=summary \
	-cp "$WORK/main:$WORK/test:$HERE/src/test/resources:$USE_CP:$ARCH:$SLF4J" \
	--scan-classpath "$WORK/test"); then
	step_failed junit
fi
step_ok junit

# Step 5a: the planted sources of the Error Prone rules. Each must fail to compile with the main compile's Error Prone
# argument, and the output names its rule and its file. ERRORPRONE_PLUGIN is that argument, shared with the main compile.
planted_errorprone() {
	local file=$1 tag=$2 out
	if out=$(javac --release 21 -encoding UTF-8 -Xlint:all -Werror -XDcompilePolicy=simple --should-stop=ifError=FLOW \
		-processorpath "$ERRORPRONE" "$ERRORPRONE_PLUGIN" "${EXPORTS[@]}" -cp "$WORK/main:$USE_CP" -d "$WORK/planted-errorprone" "$file" 2>&1); then
		echo "gate: planted-errorprone: $file compiled; Error Prone must refuse it with [$tag]" >&2
		step_failed planted-errorprone
	fi
	if ! grep -q "\[$tag\]" <<< "$out" || ! grep -q "$(basename "$file")" <<< "$out"; then
		echo "gate: planted-errorprone: the output for $file lacks [$tag] or the file name:" >&2
		echo "$out" >&2
		step_failed planted-errorprone
	fi
}
if [ -z "${ERRORPRONE_PLUGIN:-}" ]; then
	echo "gate: planted-errorprone needs ERRORPRONE_PLUGIN, the -Xplugin:ErrorProne argument of the main compile, set in gate.sh" >&2
	step_failed planted-errorprone
fi
rm -rf "$WORK/planted-errorprone" && mkdir -p "$WORK/planted-errorprone"
planted_errorprone "$HERE/src/test/planted/errorprone/org/tzi/use/tla/core/DropsResult.java" CheckReturnValue
planted_errorprone "$HERE/src/test/planted/errorprone/org/tzi/use/tla/core/UnusedLocal.java" UnusedVariable
step_ok planted-errorprone

# Step 5b: the planted sources of the Checkstyle rules. Checkstyle must refuse each, naming its rule, its file and its line.
CHECKSTYLE="$LIB/checkstyle-10.21.1-all.jar"
planted_checkstyle() {
	local file=$1 tag=$2 needle=$3 line out
	line=$(grep -n "$needle" "$file" | head -1 | cut -d: -f1)
	if out=$(java -jar "$CHECKSTYLE" -c "$HERE/checkstyle.xml" "$file" 2>&1); then
		echo "gate: planted-checkstyle: Checkstyle accepted $file; it must refuse it with [$tag]" >&2
		step_failed planted-checkstyle
	fi
	if ! grep -q "\[$tag\]" <<< "$out" || ! grep -q "$(basename "$file"):$line:" <<< "$out"; then
		echo "gate: planted-checkstyle: the output for $file lacks [$tag] at line $line:" >&2
		echo "$out" >&2
		step_failed planted-checkstyle
	fi
}
if [ ! -f "$CHECKSTYLE" ] || [ ! -f "$HERE/checkstyle.xml" ]; then
	echo "gate: planted-checkstyle needs $CHECKSTYLE and plugins/TlaPlugin/checkstyle.xml" >&2
	step_failed planted-checkstyle
fi
planted_checkstyle "$HERE/src/test/planted/checkstyle/Suppressed.java" SuppressWarnings '@SuppressWarnings'
planted_checkstyle "$HERE/src/test/planted/checkstyle/IgnoredName.java" LocalVariableName 'var unused'
step_ok planted-checkstyle

# Step 6: ruff and shellcheck on the CI scripts, in a venv of the pinned versions.
if [ ! -x "$WORK/py/bin/ruff" ]; then
	python3 -m venv "$WORK/py"
	"$WORK/py/bin/pip" install -q ruff==0.16.9 shellcheck-py==0.10.0.1
fi
(cd "$REPO" && "$WORK/py/bin/ruff" check ci) || step_failed ruff
step_ok ruff
# The scripts that came from the USE fork are not linted yet, because shellcheck reports findings in them.
(cd "$REPO" && "$WORK/py/bin/shellcheck" $(git ls-files 'ci/*.sh' 'ci/**/*.sh' ':!ci/check-role-split.sh' ':!ci/skill-checks.sh' \
	':!ci/verification-sync.sh' ':!ci/journeys/use-home.sh' ':!ci/journeys/*/run.sh')) || step_failed shellcheck
step_ok shellcheck

# Step 7: the claims line is the last line of the output.
if [ ! -f "$WORK/claims.txt" ]; then
	step_failed claims
fi
cat "$WORK/claims.txt"
if [ "$(tail -n 1 "$WORK/claims.txt")" != "$PASS_LINE" ]; then
	step_failed claims
fi
