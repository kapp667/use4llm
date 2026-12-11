#!/usr/bin/env bash
# Claim (finish predicate point 5): two cold builds give byte-identical jars and zip.
# Usage: reproducible.sh <artifact paths, comma-separated, relative to the export> -- <build command...>
# Runs on: two separate `git archive` exports of HEAD, each built from nothing with the command.
#   For Bazel, the command must use a fresh --output_user_root per export, which a path under the
#   export gives.
# Pass predicate: both builds exit 0, and every listed artifact has the same sha256 in both.
#   Exit 0 on pass, 1 on fail with the differing artifacts.
# Measured on the Maven base: two `./mvnw -o -pl use-core package` builds give the same jar.
# Broken variant: a build with `--stamp`, whose deploy jar records the build time. It needs the
#   production build, so W7 runs it.
set -u
[ $# -ge 3 ] && [ "$2" = "--" ] || { echo "usage: $0 <a,b,...> -- <cmd...>" >&2; exit 2; }
IFS=, read -ra arts <<<"$1"; shift 2
repo=$(git rev-parse --show-toplevel) || exit 2
work=$(mktemp -d); trap 'rm -rf "$work"' EXIT
for r in a b; do
	mkdir "$work/$r" && git -C "$repo" archive HEAD | tar -x -C "$work/$r"
	(cd "$work/$r" && "$@") >"$work/$r.log" 2>&1 || { echo "FAIL: build $r exits non-zero"; tail -5 "$work/$r.log"; exit 1; }
	(cd "$work/$r" && sha256sum "${arts[@]}") >"$work/$r.sha" || { echo "FAIL: an artifact is missing in build $r"; exit 1; }
	sleep 2
done
if diff "$work/a.sha" "$work/b.sha"; then echo "PASS: ${#arts[@]} artifacts identical"; exit 0; fi
echo "FAIL: the two builds differ"; exit 1
