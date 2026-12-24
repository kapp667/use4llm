#!/usr/bin/env bash
# Save an open unit's briefs, spec, evidence and hidden checks on the branch claude/open-unit-<unit name>, so a
# new session can recover them. The branch has its own history, holds only units/<unit name>/, and is never
# merged. The unit's code branch never gets these files, so an implementer's checkout never sees them.
# Usage: prototypes/use-to-tla/ci/save-open-unit.sh <unit scratch dir> <unit name> [<remote url>]
# The scratch dir has the layout save-unit.py reads, and save-unit.py scrubs the paths and refuses a leak.
# The work runs in a temporary clone. Each run adds one commit with the folder as it is now, and pushes it
# through this repository's pre-push hook. The remote defaults to this checkout's origin.
# Recover: git fetch origin claude/open-unit-<unit name> && git archive FETCH_HEAD prototypes/use-to-tla/units/<unit name> | tar -x -C <folder>
set -euo pipefail
if [ "$#" -lt 2 ] || [ "$#" -gt 3 ]; then sed -n '5p' "$0" >&2; exit 2; fi
src=$(cd "$1" && pwd); name=$2
here=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
repo=$(cd "$here/../../.." && pwd)
url=${3:-$(git -C "$repo" remote get-url origin)}
branch=claude/open-unit-$name
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT

git init -q "$tmp/clone"
cd "$tmp/clone"
git remote add origin "$url"
if git fetch -q --depth 1 origin "refs/heads/$branch" 2>/dev/null; then
	git checkout -q -b "$branch" FETCH_HEAD
else
	git checkout -q --orphan "$branch"
fi
git config core.hooksPath "$repo/prototypes/use-to-tla/githooks"
# save-unit.py writes under the repository that holds it, so it runs from a copy in the clone.
mkdir -p prototypes/use-to-tla/ci ci
cp "$repo/prototypes/use-to-tla/ci/save-unit.py" prototypes/use-to-tla/ci/
cp "$repo/ci/leak.pattern" ci/
rm -rf "prototypes/use-to-tla/units/$name"
python3 -I prototypes/use-to-tla/ci/save-unit.py "$src" "$name" >/dev/null
rm -rf prototypes/use-to-tla/ci ci
git add -A "prototypes/use-to-tla/units/$name"
if git diff --cached --quiet; then echo "$branch: no change"; exit 0; fi
git -c user.name="$(git -C "$repo" config user.name)" -c user.email="$(git -C "$repo" config user.email)" \
	commit -q -m "chore(units): save open unit $name"
git push -q origin "HEAD:refs/heads/$branch"
echo "$branch: saved $(git ls-files | wc -l) files at $(git rev-parse --short HEAD)"
