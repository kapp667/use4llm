#!/usr/bin/env bash
# The checks of the TLA+ plugin that its Maven build does not run. Usage: gate.sh <USE home> <work dir>
# The USE home holds lib/use-gui.jar and lib/use-core-*.jar of the fork's TLA+ build. The plugin's Maven build
# (./mvnw -pl plugins/TlaPlugin -am verify) compiles the main classes into plugins/TlaPlugin/target/classes and runs
# the drift check, the JUnit tests and the ArchUnit rules. Prints one line per passing step. Exit 0 when every step
# passes, 1 when a step fails, 2 on a wrong call or a missing input.
set -euo pipefail

if [ "$#" -ne 2 ]; then
	echo "usage: gate.sh <USE home> <work dir>" >&2
	exit 2
fi
HERE=$(cd "$(dirname "$0")" && pwd)
MAIN="$HERE/target/classes"
if [ ! -d "$MAIN" ]; then
	echo "missing input: $MAIN" >&2
	exit 2
fi
USE_HOME=$(cd "$1" && pwd)
WORK=$(mkdir -p "$2" && cd "$2" && pwd)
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
# The with-dependencies jar of Error Prone 2.41.0 lacks the dataflow classes of its parent pom (measured: NoClassDefFoundError).
ERRORPRONE="$LIB/error_prone_core-2.41.0-with-dependencies.jar:$LIB/dataflow-errorprone-3.41.0-eisop1.jar"
# R15 and R15b, as the main compile of plugins/TlaPlugin/pom.xml runs them.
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

# Step 2: Checkstyle, one module: no @SuppressWarnings in the main sources.
if ! java -jar "$LIB/checkstyle-10.21.1-all.jar" -c "$HERE/checkstyle.xml" "$HERE/src/main/java"; then
	step_failed checkstyle
fi
step_ok checkstyle

# Step 3: the planted sources of the Error Prone rules. Each must fail to compile with the main compile's Error Prone
# argument, and the output names its rule and its file.
planted_errorprone() {
	local file=$1 tag=$2 out
	if out=$(javac --release 21 -encoding UTF-8 -Xlint:all -Werror -XDcompilePolicy=simple --should-stop=ifError=FLOW \
		-processorpath "$ERRORPRONE" "$ERRORPRONE_PLUGIN" "${EXPORTS[@]}" -cp "$MAIN:$USE_CP" -d "$WORK/planted-errorprone" "$file" 2>&1); then
		echo "gate: planted-errorprone: $file compiled; Error Prone must refuse it with [$tag]" >&2
		step_failed planted-errorprone
	fi
	if ! grep -q "\[$tag\]" <<< "$out" || ! grep -q "$(basename "$file")" <<< "$out"; then
		echo "gate: planted-errorprone: the output for $file lacks [$tag] or the file name:" >&2
		echo "$out" >&2
		step_failed planted-errorprone
	fi
}
rm -rf "$WORK/planted-errorprone" && mkdir -p "$WORK/planted-errorprone"
planted_errorprone "$HERE/src/test/planted/errorprone/org/tzi/use/tla/core/DropsResult.java" CheckReturnValue
planted_errorprone "$HERE/src/test/planted/errorprone/org/tzi/use/tla/core/UnusedLocal.java" UnusedVariable
step_ok planted-errorprone

# Step 4: the planted sources of the Checkstyle rules. Checkstyle must refuse each, naming its rule, its file and its line.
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
planted_checkstyle "$HERE/src/test/planted/checkstyle/Suppressed.java" SuppressWarnings '@SuppressWarnings'
planted_checkstyle "$HERE/src/test/planted/checkstyle/IgnoredName.java" LocalVariableName 'var unused'
step_ok planted-checkstyle
