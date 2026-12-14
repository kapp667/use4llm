#!/usr/bin/env bash
# Run the whole lead gate on a worktree: ci/gate.sh with the USE 7.5.0 release, the JUnit jars,
# the USE test corpus and the end-to-end journeys. A run counts only after it prints
# `ALL GATES PASS`; any other last line, or a non-zero exit, is a failure.
# Usage: ci/lead-gate.sh <worktree> <out dir> [<journeys dir>]
#   worktree:     a checkout of this repository whose ci/gate.sh is run, with
#                 bazel-bin/use-assembly/use_home/lib/plugins/ModelValidatorPlugin.jar built by
#                 bazel build //use-assembly:use_home
#   out dir:      one log per gate
#   journeys dir: defaults to ci/journeys next to this script
# Downloads, once, into $MV_CACHE (default $HOME/.cache/use4llm-gate), checked by SHA-256 where
# CI checks one, and reuses them on later runs:
#   use/        USE 7.5.0 binary release: github.com/useocl/use, release v7.5.0
#   junit/      junit-4.13.2.jar and hamcrest-core-1.3.jar: repo1.maven.org
#   use-tests/  USE's test files (use-core/src/test/resources, use-gui/src/it/resources):
#               tag v7.5.0 of github.com/useocl/use, which must name commit af444c4
# Needs curl, unzip, git, sha256sum, tar and a JDK 21 on PATH. Delete a folder of the cache to
# fetch it again.
set -euo pipefail

[ "$#" -eq 2 ] || [ "$#" -eq 3 ] || { sed -n '2,16p' "$0" >&2; exit 2; }
here="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
worktree="$(cd "$1" && pwd)"
mkdir -p "$2"; out="$(cd "$2" && pwd)"
journeys="$(cd "${3:-$here/journeys}" && pwd)"
cache="${MV_CACHE:-$HOME/.cache/use4llm-gate}"
mkdir -p "$cache"; cache="$(cd "$cache" && pwd)"
[ -x "$worktree/ci/gate.sh" ] || { echo "$worktree/ci/gate.sh not found" >&2; exit 2; }

USE_VERSION=7.5.0
USE_ZIP_SHA256=9b5a49d1d2345e65d1da8518008887e8bc12df388b6eef08228c5a1052618d10
JUNIT_SHA256=8e495b634469d64fb8acfa3495a065cbacc8a0fff55ce1e31007be4c16dc57d3
HAMCREST_SHA256=66fdef91e9739348df7a096aa384a5685f4e875584cce89386a7a47251c4d8e9
USE_COMMIT=af444c47534c4ef9254f24034757e5a499edf660

fetch() { curl -fsSL --retry 5 --retry-delay 10 --retry-all-errors -o "$2" "$1"; }

if [ ! -d "$cache/use" ]; then
	echo "fetching the USE $USE_VERSION release"
	tmp="$(mktemp -d "$cache/use.XXXXXX")"
	zip="use-$USE_VERSION-use-bin.zip"
	fetch "https://github.com/useocl/use/releases/download/v$USE_VERSION/$zip" "$tmp/$zip"
	echo "$USE_ZIP_SHA256  $tmp/$zip" | sha256sum --check --quiet
	mkdir "$tmp/use"; unzip -q "$tmp/$zip" -d "$tmp/use"
	mv "$tmp/use" "$cache/use"; rm -rf "$tmp"
fi

if [ ! -d "$cache/junit" ]; then
	echo "fetching JUnit"
	tmp="$(mktemp -d "$cache/junit.XXXXXX")"
	base=https://repo1.maven.org/maven2
	fetch "$base/junit/junit/4.13.2/junit-4.13.2.jar" "$tmp/junit-4.13.2.jar"
	fetch "$base/org/hamcrest/hamcrest-core/1.3/hamcrest-core-1.3.jar" "$tmp/hamcrest-core-1.3.jar"
	echo "$JUNIT_SHA256  $tmp/junit-4.13.2.jar" | sha256sum --check --quiet
	echo "$HAMCREST_SHA256  $tmp/hamcrest-core-1.3.jar" | sha256sum --check --quiet
	mv "$tmp" "$cache/junit"
fi

if [ ! -d "$cache/use-tests" ]; then
	echo "fetching USE's test files"
	tmp="$(mktemp -d "$cache/use-tests.XXXXXX")"
	git init -q "$tmp/src"
	git -C "$tmp/src" fetch -q --depth 1 https://github.com/useocl/use.git "refs/tags/v$USE_VERSION"
	[ "$(git -C "$tmp/src" rev-parse 'FETCH_HEAD^{commit}')" = "$USE_COMMIT" ] \
		|| { echo "tag v$USE_VERSION does not name $USE_COMMIT" >&2; exit 1; }
	mkdir "$tmp/use-tests"
	git -C "$tmp/src" archive FETCH_HEAD use-core/src/test/resources use-gui/src/it/resources | tar -x -C "$tmp/use-tests"
	mv "$tmp/use-tests" "$cache/use-tests"; rm -rf "$tmp"
fi

# The release zip has a top folder: pass the folder that holds examples/ and lib/.
use="$(find "$cache/use" -maxdepth 2 -type d -name examples | sort | sed -n 1p)"
[ -n "$use" ] || { echo "examples folder not found under $cache/use" >&2; exit 1; }
exec "$worktree/ci/gate.sh" "$(dirname "$use")" "$worktree/bazel-bin/use-assembly/use_home/lib/plugins/ModelValidatorPlugin.jar" "$cache/junit" "$cache/use-tests" "$out" "$journeys"
