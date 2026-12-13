#!/usr/bin/env bash
# Test the upstream POM section of ci/upstream-watch.sh on a small fork and small copies of the four upstream
# repositories, with a stub `gh` that finds nothing. The fork's build/model.toml records one blob per upstream POM. The
# report must hold a section "## Upstream POMs" with one line per row: `same` when the row equals the blob of that POM
# on the fetched upstream main, `differs` when it does not, and `upstream=absent` when upstream has no such file.
# Usage: ci/test-upstream-watch.sh [<script>]   (default: ci/upstream-watch.sh)
# Prints one PASS or FAIL line per case, then UPSTREAM WATCH TEST OK, or exits 1.
set -euo pipefail
# Under Bazel the build supplies jq and the other tools the script needs (build/junit/tool_path.sh).
# shellcheck source=/dev/null
[ -z "${JUNIT_TOOLS:-}" ] || . "$TEST_SRCDIR/_main/build/junit/tool_path.sh"

script="$(realpath "${1:-$(dirname "${BASH_SOURCE[0]}")/upstream-watch.sh}")"
work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT
export GIT_AUTHOR_NAME=test GIT_AUTHOR_EMAIL=test@example.invalid
export GIT_COMMITTER_NAME=test GIT_COMMITTER_EMAIL=test@example.invalid
bad=0
check() { if [ "$2" = "$3" ]; then echo "PASS $1"; else printf 'FAIL %s\n  want: %s\n  got:  %s\n' "$1" "$3" "$2"; bad=1; fi; }

# The four upstream repositories, each with one commit dated today. useocl/use holds two POMs and the plugin folder.
today="$(date -u +%F)"
for repo in useocl/use useocl/use_plugins useocl/plugin_monitor useocl/use_next; do
	d="$work/hosting/$repo"
	git init -q -b main "$d"
	git -C "$d" config uploadpack.allowFilter true
	echo "$repo" > "$d/README"
	git -C "$d" add -A
	GIT_AUTHOR_DATE="${today}T12:00:00Z" GIT_COMMITTER_DATE="${today}T12:00:00Z" git -C "$d" commit -q -m "A change of $repo"
done
use="$work/hosting/useocl/use"
mkdir -p "$use/use-assembly/src/main/resources/plugins" "$use/use-core"
: > "$use/use-assembly/src/main/resources/plugins/Some.jar"
echo '<project>core</project>' > "$use/use-core/pom.xml"
echo '<project>root</project>' > "$use/pom.xml"
git -C "$use" add -A
git -C "$use" commit -q -m "Add POMs"
core="$(git -C "$use" rev-parse HEAD:use-core/pom.xml)"
root="$(git -C "$use" rev-parse HEAD:pom.xml)"

# A gh that finds no issue, repository or fork, and one repository for the code search.
mkdir "$work/bin"
cat > "$work/bin/gh" <<'STUB'
#!/usr/bin/env bash
case "$*" in
	*search/code*) echo '[{"incomplete_results":false,"total_count":1,"items":[{"repository":{"full_name":"x/validator"}}]}]' ;;
	*search/*) echo '[{"incomplete_results":false,"total_count":0,"items":[]}]' ;;
esac
STUB
chmod +x "$work/bin/gh"

fork="$work/fork"
git init -q -b main "$fork"
mkdir -p "$fork/ci" "$fork/build"
cp "$script" "$fork/ci/upstream-watch.sh"
other="0123456789abcdef0123456789abcdef01234567"
gone="fedcba9876543210fedcba9876543210fedcba98"
cat > "$fork/build/model.toml" <<TOML
[upstream_pom]
"pom.xml" = "$root"
"use-core/pom.xml" = "$other"
"use-gui/pom.xml" = "$gone"
TOML
git -C "$fork" add -A
git -C "$fork" commit -q -m fork

status=0
report="$(cd "$fork" && PATH="$work/bin:$PATH" GIT_CONFIG_COUNT=1 GIT_CONFIG_KEY_0="url.file://$work/hosting/.insteadOf" \
	GIT_CONFIG_VALUE_0="https://github.com/" bash ci/upstream-watch.sh "$today" 2> "$work/err")" || status=$?
check "watch: exit status" "$status" 0
check "watch: the POM section is there" "$(grep -c '^## Upstream POMs$' <<< "$report")" 1
section="$(sed -n '/^## Upstream POMs$/,/^## /p' <<< "$report" | sed -n 's/^- //p;/^[a-z]/p')"
check "watch: a row equal to upstream is same" "$(grep -c "^same pom.xml model=${root:0:12} upstream=${root:0:12}\$" <<< "$section")" 1
check "watch: a row that differs is named with both blobs" \
	"$(grep -c "^differs use-core/pom.xml model=${other:0:12} upstream=${core:0:12}\$" <<< "$section")" 1
check "watch: a POM absent upstream prints upstream=absent" \
	"$(grep -c "^differs use-gui/pom.xml model=${gone:0:12} upstream=absent\$" <<< "$section")" 1
check "watch: one line per row" "$(grep -c '^\(same\|differs\) ' <<< "$section")" 3

[ "$bad" -eq 0 ] || exit 1
echo "UPSTREAM WATCH TEST OK"
