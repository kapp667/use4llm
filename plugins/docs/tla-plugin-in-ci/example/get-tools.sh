#!/usr/bin/env bash
# Puts USE with the TLA+ plugin in tools/use-7.5.0/ and TLC in tools/tla2tools.jar.
# The versions of USE, TLC and Bazelisk are pinned here and nowhere else.
# Usage: ./get-tools.sh   (from the folder that holds this file; safe to run again)
set -euo pipefail

# No published release holds the plugin, so the script builds this commit of kapp667/use4llm.
USE4LLM_COMMIT=de9025c3dfe953d6c5cacedafb8fd98ba10dc1cf

# The plugin accepts only the jar with this sha256.
TLC_URL=https://github.com/kapp667/use4llm/releases/download/tla2tools-2.0-2026-11-28/tla2tools.jar
TLC_SHA256=df7cef5d37bcca879817424c001696e07fd094d68a72690449af3045fd972469

# Bazelisk downloads the Bazel version that the commit names.
BAZELISK_URL=https://github.com/bazelbuild/bazelisk/releases/download/v1.26.0/bazelisk-linux-amd64
BAZELISK_SHA256=6539c12842ad76966f3d493e8f80d67caa84ec4a000e220d5459833c967c12bc

# fetch <url> <sha256> <file>: a file whose sha256 is wrong never gets the name <file>.
fetch() {
	if [ -f "$3" ] && echo "$2  $3" | sha256sum --check --status; then
		return
	fi
	curl -fsSL --retry 4 -o "$3.part" "$1"
	echo "$2  $3.part" | sha256sum --check --strict --quiet
	mv "$3.part" "$3"
}

mkdir -p tools
fetch "$TLC_URL" "$TLC_SHA256" tools/tla2tools.jar

# The commit file is written last, so an interrupted run leaves no build that the next run accepts.
if [ -d tools/use-7.5.0 ] && [ "$(cat tools/use4llm-commit 2>/dev/null)" = "$USE4LLM_COMMIT" ]; then
	echo "tools/ is up to date: use4llm $USE4LLM_COMMIT"
	exit 0
fi
rm -rf tools/use4llm-commit tools/use-7.5.0

work="$PWD/tools/build"
bazel() { (cd "$work/use4llm" && BAZELISK_HOME="$work/bazelisk-home" "$work/bazelisk" --output_user_root="$work/bazel" "$@"); }
clean() {
	[ -d "$work" ] || return 0
	bazel shutdown >/dev/null 2>&1 || true
	chmod -R u+w "$work"   # Bazel makes its outputs read-only
	rm -rf "$work"
}
clean
trap clean EXIT
mkdir -p "$work/use4llm"

fetch "$BAZELISK_URL" "$BAZELISK_SHA256" "$work/bazelisk"
chmod +x "$work/bazelisk"

git -C "$work/use4llm" init --quiet
git -C "$work/use4llm" fetch --quiet --depth 1 https://github.com/kapp667/use4llm.git "$USE4LLM_COMMIT"
git -C "$work/use4llm" checkout --quiet FETCH_HEAD

bazel build //use-assembly:release_zip
unzip -q "$work/use4llm/bazel-bin/use-assembly/use-7.5.0-use-bin.zip" -d "$work/unpacked"
mv "$work/unpacked/use-7.5.0" tools/use-7.5.0
echo "$USE4LLM_COMMIT" > tools/use4llm-commit
echo "tools/ is ready: use4llm $USE4LLM_COMMIT"
