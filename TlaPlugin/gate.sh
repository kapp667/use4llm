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
REPO=$(cd "$HERE/.." && pwd)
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
	-processorpath "$ERRORPRONE" '-Xplugin:ErrorProne' "${EXPORTS[@]}" \
	-cp "$USE_CP" -d "$WORK/main" "@$WORK/main-sources.txt"; then
	step_failed main-compile
fi
step_ok main-compile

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
		echo "gate: drift TlaPlugin/$f differs from the file generated from TlaPlugin/model/tla-plugin.use; regenerate it with SelfModelGenerator and commit it" >&2
		drift=1
	fi
done
if [ "$drift" -ne 0 ] || [ "$generate_status" -ne 0 ]; then
	step_failed drift
fi
step_ok drift

# Step 4: the plugin jar. Its manifest names the plugin main class, which USE's runtime loads.
(cd "$WORK/main" && cp "$HERE/useplugin.xml" . && jar cfe "$WORK/TlaPlugin.jar" org.tzi.use.tla.shell.TlaPlugin -C "$WORK/main" .)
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

# Step 6: ruff and shellcheck on the CI scripts, in a venv of the pinned versions.
if [ ! -x "$WORK/py/bin/ruff" ]; then
	python3 -m venv "$WORK/py"
	"$WORK/py/bin/pip" install -q ruff==0.16.9 shellcheck-py==0.10.0.1
fi
(cd "$REPO" && "$WORK/py/bin/ruff" check ci) || step_failed ruff
step_ok ruff
(cd "$REPO" && "$WORK/py/bin/shellcheck" $(git ls-files 'ci/*.sh' 'ci/**/*.sh')) || step_failed shellcheck
step_ok shellcheck

# Step 7: the claims line is the last line of the output.
if [ ! -f "$WORK/claims.txt" ]; then
	step_failed claims
fi
cat "$WORK/claims.txt"
if [ "$(tail -n 1 "$WORK/claims.txt")" != "$PASS_LINE" ]; then
	step_failed claims
fi
