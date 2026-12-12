#!/usr/bin/env bash
# Check every URL of the bazel-reference skill against the pins of its "Pinned versions" table.
# Usage: check.sh [skill file]   check every URL; prints OK or FAIL per URL, then ALL URLS OK
#        check.sh read <url>     print one page: bazel.build as Markdown, GitHub through git
# A bazel.build URL must sit under the Bazel pin and answer HTTP 200. A GitHub URL must be
# github.com/<repo>/blob/<pin>/<path>, with <repo> and <pin> from one table row, and <path> must
# exist at that tag. check.sh reads GitHub through git, which needs no API access. A URL on any
# other host fails, and so does a URL with a fragment.
set -u
here="$(cd "$(dirname "$0")" && pwd)"
work="$(mktemp -d)"; trap 'rm -rf "$work"' EXIT

# pin <name-or-repo>: the pin of the table row whose Tool or Docs cell matches.
pin() { awk -F'|' -v k="$1" '{ for (i = 2; i <= 4; i++) gsub(/^[ `]+|[ `]+$/, "", $i) }
	$2 == k || $4 == k { print $3; exit }' "$skill"; }

# gh <url>: fetch the tag of a pinned GitHub URL into $work and print "<git dir> <path>".
gh() {
	local rest="${1#https://github.com/}" repo tag path dir
	repo="$(cut -d/ -f1-2 <<<"$rest")"; tag="$(cut -d/ -f4 <<<"$rest")"; path="$(cut -d/ -f5- <<<"$rest")"
	[ "$(cut -d/ -f3 <<<"$rest")" = blob ] || { echo "not a blob URL" >&2; return 1; }
	[ -n "$(pin "$repo")" ] || { echo "repository $repo has no pin" >&2; return 1; }
	[ "$tag" = "$(pin "$repo")" ] || { echo "tag $tag is not the pin $(pin "$repo")" >&2; return 1; }
	dir="$work/${repo//\//_}@$tag"
	[ -d "$dir" ] || { git init -q "$dir" && git -C "$dir" fetch -q --depth 1 --filter=blob:none \
		"https://github.com/$repo" "refs/tags/$tag"; } || { echo "cannot fetch $repo $tag" >&2; return 1; }
	[ -n "$(git -C "$dir" ls-tree FETCH_HEAD -- "$path")" ] || { echo "no $path at $tag" >&2; return 1; }
	echo "$dir $path"
}

if [ "${1:-}" = read ]; then
	skill="$here/SKILL.md"; url="${2:?usage: check.sh read <url>}"
	case "$url" in
		https://bazel.build/*) curl -fsSL --max-time 60 "$url.md" ;;
		https://github.com/*) loc="$(gh "$url")" || exit 1; git -C "${loc%% *}" show "FETCH_HEAD:${loc#* }" ;;
		*) echo "not a pinned documentation host: $url" >&2; exit 1 ;;
	esac
	exit
fi

skill="${1:-$here/SKILL.md}"
bazel="$(pin Bazel)"; [ -n "$bazel" ] || { echo "no Bazel pin in $skill" >&2; exit 2; }
urls="$(grep -oE 'https://[^ <>`|)]+' "$skill" | grep -vxF "https://bazel.build/versions/$bazel/" | sort -u)"
[ -n "$urls" ] || { echo "no URL in $skill" >&2; exit 2; }
fail=0
for url in $urls; do
	why=
	case "$url" in
		*'#'*) why="fragment not checked" ;;
		"https://bazel.build/versions/$bazel/"*)
			code="$(curl -s -o /dev/null -w '%{http_code}' --max-time 60 "$url")"
			[ "$code" = 200 ] || why="HTTP $code" ;;
		https://bazel.build/*) why="not under the pinned Bazel $bazel" ;;
		https://github.com/*) why="$(gh "$url" 2>&1 >/dev/null)" ;;
		*) why="not a pinned documentation host" ;;
	esac
	if [ -z "$why" ]; then echo "OK $url"; else echo "FAIL $url: $why"; fail=1; fi
done
if [ "$fail" = 0 ]; then echo "ALL URLS OK"; else echo "SOME URLS FAIL"; exit 1; fi
