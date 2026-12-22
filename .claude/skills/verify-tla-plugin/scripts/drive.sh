#!/usr/bin/env bash
# Runs one journey through the real USE shell with the plugin and judges it.
# Usage: drive.sh <USE home> <plugin jar> <journey dir> <evidence dir> [tla2tools.jar]
# A journey dir holds:
#   in/            files copied into a fresh run folder (models, a prefilled out/)
#   cmds           the shell commands, one per line; @TLC_JAR@ stands for the tla2tools.jar argument and
#                  @RUN@ for the run folder (USE resolves a relative path of `open` against another folder)
#   in-repo        optional: repository paths, one per line, copied into the run folder under their base names.
#                  A journey that needs a file of the repository reads it from there, so no copy can drift
#   mode           "stdin" (no model file, commands on stdin) or "spec <model file in in/>"
#   jvm-flags      optional: JVM flags for the USE process, one per line, for a journey that needs a small stack or
#                  heap
#   expected.txt   the normalized transcript of the run without -q
#   expected-exit  the exit status: of the -q run in spec mode, of the only run in stdin mode
#   expected-files.txt  "<sha256> <path>" of every file under the run folder's out/ after the run, sorted
# Evidence goes to <evidence dir>/<journey name>/. The run folders are deleted; the evidence stays.
# Prints "PASS <journey>" (exit 0) or "FAIL <journey>" and the diffs (exit 1).
set -euo pipefail
if [ "$#" -lt 4 ]; then
	echo "usage: drive.sh <USE home> <plugin jar> <journey dir> <evidence dir> [tla2tools.jar]" >&2
	exit 2
fi
use_home=$(cd "$1" && pwd)
journey=$(cd "$3" && pwd)
name=$(basename "$journey")
ev=$(mkdir -p "$4/$name" && cd "$4/$name" && pwd)
tlc=${5:-}
here=$(cd "$(dirname "$0")" && pwd)
repo=$(cd "$here/../../../.." && pwd)
scratch=$(mktemp -d)
trap 'rm -rf "$scratch"' EXIT
"$here/use-home.sh" "$use_home" "$2" "$scratch/home"
gui="$use_home/lib/use-gui.jar"
read -r mode spec < "$journey/mode" || true
jvm=(-Djava.util.prefs.userRoot="$scratch" -Djava.io.tmpdir="$scratch")
if [ -f "$journey/jvm-flags" ]; then mapfile -t -O 2 jvm < "$journey/jvm-flags"; fi

# Copies in/ into a fresh run folder and writes the commands with the jar path filled in.
prepare() {
	rm -rf "$scratch/run"
	mkdir -p "$scratch/run"
	if [ -d "$journey/in" ]; then cp -a "$journey/in/." "$scratch/run/"; fi
	if [ -f "$journey/in-repo" ]; then
		while read -r path; do cp "$repo/$path" "$scratch/run/"; done < "$journey/in-repo"
	fi
	sed -e "s|@TLC_JAR@|$tlc|g" -e "s|@RUN@|$scratch/run|g" "$journey/cmds" > "$scratch/run/cmds.cmd"
}
# Lists every file under out/ with its sha256, relative to the run folder.
files() {
	(cd "$scratch/run" && if [ -d out ]; then find out -type f -print0 | sort -z | xargs -0 -r sha256sum; fi)
}
# Drops the JVM's "Picked up" lines and replaces the run folder and the jar path with fixed names.
normalize() {
	local args=(-e "s|$scratch/run|<run>|g" -e "s|$scratch/home|<home>|g")
	if [ -n "$tlc" ]; then args+=(-e "s|$tlc|<tla2tools.jar>|g"); fi
	grep -v '^Picked up ' | sed "${args[@]}" || true
}

prepare
set +e
if [ "$mode" = stdin ]; then
	(cd "$scratch/run" && java "${jvm[@]}" -jar "$gui" -H="$scratch/home" -nogui -nr < cmds.cmd > "$ev/transcript.raw" 2>&1)
	status=$?
else
	(cd "$scratch/run" && java "${jvm[@]}" -jar "$gui" -H="$scratch/home" -nogui -nr "$spec" cmds.cmd < /dev/null > "$ev/transcript.raw" 2>&1)
	files > "$ev/files-transcript-run.txt"
	prepare
	(cd "$scratch/run" && java "${jvm[@]}" -jar "$gui" -H="$scratch/home" -nogui -nr -q "$spec" cmds.cmd < /dev/null > "$ev/quiet.raw" 2>&1)
	status=$?
fi
set -e
normalize < "$ev/transcript.raw" > "$ev/transcript.txt"
files > "$ev/files.txt"
echo "$status" > "$ev/exit"
cp "$journey/cmds" "$ev/cmds"

ok=1
diff -u "$journey/expected.txt" "$ev/transcript.txt" > "$ev/transcript.diff" || ok=0
diff -u "$journey/expected-files.txt" "$ev/files.txt" > "$ev/files.diff" || ok=0
if [ -f "$ev/files-transcript-run.txt" ]; then
	diff -u "$journey/expected-files.txt" "$ev/files-transcript-run.txt" >> "$ev/files.diff" || ok=0
fi
[ "$(cat "$journey/expected-exit")" = "$status" ] || { echo "exit $status, expected $(cat "$journey/expected-exit")" > "$ev/exit.diff"; ok=0; }
if [ "$ok" -eq 1 ]; then
	echo "PASS $name" | tee "$ev/verdict"
else
	echo "FAIL $name" | tee "$ev/verdict"
	cat "$ev"/*.diff
	exit 1
fi
