#!/usr/bin/env bash
# Claim (finish predicate point 1, owner row of 2026-12-11T17:00:00Z): no build file names the
#   archived repository kapp667/use4llm-plugins.
# Usage: archived-repo.sh [tree]   (default: the repository in the current folder)
# Runs on: the files `git ls-files` lists in a git tree, or every file of a plain folder.
# Pass predicate: no file under `.github/`, `ci/` or `use-assembly/`, no `pom.xml`, no
#   `build/model.toml`, and no Bazel file (`MODULE.bazel`, `MODULE.bazel.lock`, `BUILD.bazel`, `BUILD`,
#   `*.bzl`, `.bazelrc`, `.bazelversion`, `WORKSPACE*`, `*_install.json`) contains the string
#   `kapp667/use4llm-plugins`. Exit 0 on pass, 1 on fail with each hit.
#   `buildgen.py` applies the same scope in its `archived-repo` audit rule.
# Broken variant: the tree `run/evidence/inputs/archived-tree`, whose `pr.yml` fetches
#   `tla2tools.jar` from the archived repository.
set -u
tree=${1:-.}
cd "$tree" || exit 2
if [ -e .git ]; then files=$(git ls-files); else files=$(find . -type f | sed 's|^\./||'); fi
build=$(grep -E '^(\.github|ci|use-assembly)/|(^|/)(pom\.xml|MODULE\.bazel(\.lock)?|BUILD\.bazel|BUILD|\.bazelrc|\.bazelversion|WORKSPACE[^/]*|[^/]*\.bzl|[^/]*_install\.json)$|^build/model\.toml$' <<<"$files")
hits=$(cd . && printf '%s\n' "$build" | grep -v '^$' | tr '\n' '\0' | xargs -0 -r grep -nF 'kapp667/use4llm-plugins' --)
[ -z "$hits" ] && { echo "PASS: no build file names kapp667/use4llm-plugins"; exit 0; }
printf '%s\n' "$hits"; echo "FAIL: $(wc -l <<<"$hits") lines"; exit 1
