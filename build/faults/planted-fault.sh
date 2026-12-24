#!/usr/bin/env bash
# Runs every row of build/faults/faults.tsv on its own export of HEAD (U6, B21).
# Usage: bazel run --config=ci //build/faults:all [-- [--changes <rev>..<rev>] [--list] <patch name>...]
# No name selects every row. --changes keeps the rows whose result that git range can move: a row whose patch or
# patched files changed, a `bazel build` or `bazel test` row whose targets, at HEAD, read a changed source or BUILD
# file (bazel query), a row whose command declared_reads lists and that reads a changed file, and every other row. A change to this runner,
# its table or the Bazel configuration keeps every row. The full.yml push run passes the range of the push; the nightly
# run and a dispatch run every row. --list prints the kept rows and runs none.
# A row passes when its command exits non-zero on the patched export and prints a line that matches its regex. The
# clean export must pass each distinct command once per run. Every export has its own Bazel output root. Exports share
# the disk cache and the repository cache, through FAULT_BAZEL_FLAGS (for example "--disk_cache=<dir>").
# Exits 0 when every selected row passes, else 1 and names each failing patch.
set -uo pipefail
[ -n "${BUILD_WORKSPACE_DIRECTORY:-}" ] || { echo "planted-fault: run me with bazel run" >&2; exit 2; }
ws="$BUILD_WORKSPACE_DIRECTORY"
table="$ws/build/faults/faults.tsv"
real_bazel="$(command -v bazel)" || { echo "planted-fault: no bazel on PATH" >&2; exit 2; }
work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT
since="" list=""
while [ $# -gt 0 ]; do
	case "$1" in
	--changes) since="${2:?planted-fault: --changes needs a git range}"; shift 2 ;;
	--list) list=1; shift ;;
	*) break ;;
	esac
done
want=("$@")
failed=()

changed=""
if [ -n "$since" ]; then
	if changed="$(git -C "$ws" diff --name-only "$since" 2>/dev/null)"; then
		echo "planted-fault: the rows whose result $since can move"
	else
		echo "planted-fault: $since is not a range of this checkout, so every row runs"
		since=""
	fi
fi

# The labels of a command that only builds or tests targets, or a failure for any other command.
plain_targets() { # <command>
	local re='^([A-Z_]+="[^"]*" )*bazel (build|test)( --[a-z_]+(=[a-z]+)?)*( //[^ ;&|<>]+)+$'
	[[ "$1" =~ $re ]] || return 1
	grep -o '//[^ ]*' <<<"$1"
}

# The workspace files that the targets read: their source files and the BUILD and .bzl files that define them. An
# external file is pinned by MODULE.bazel.lock, which keeps every row.
target_files() { # <label>...
	local set="set($*)"
	(cd "$ws" && "$real_bazel" query --output=label "buildfiles(deps($set)) + kind('source file', deps($set))") 2>/dev/null |
		sed -n 's#^//\([^:]*\):\(.*\)$#\1/\2#p' | sed 's#^/##'
}

# The files and labels that a command, other than a build or test of labels, reads beyond its row's patch. The same
# command also judges the clean tree on every push (noop-build.sh and rerun-scope.sh in pr.yml, reproducible.sh in
# full.yml), so a row's
# result can move only through these. A command that is not listed reads the whole tree, and its rows run on every push.
declared_reads() { # <command>
	case "$1" in
	"ci/reproducible.sh --config=ci") echo "ci/reproducible.sh //use-assembly:release_zip" ;;
	"ci/noop-build.sh --config=ci") echo "ci/noop-build.sh" ;;
	"ci/rerun-scope.sh --config=ci") echo "ci/rerun-scope.sh ci/rerun-scope.tsv" ;;
	*) return 1 ;;
	esac
}

# True when the row's result can differ from its result at $since.
moved() { # <patch> <command>
	local labels files
	[ -z "$since" ] && return 0
	grep -qxE 'build/faults/(planted-fault\.sh|faults\.tsv|BUILD\.bazel)|MODULE\.bazel(\.lock)?|\.bazelrc|\.bazelversion' <<<"$changed" && return 0
	files="$(printf 'build/faults/%s\n' "$1"; [ -f "$ws/build/faults/$1" ] && sed -n 's#^+++ b/##p; s#^--- a/##p' "$ws/build/faults/$1")"
	grep -qxFf <(grep -v '^$' <<<"$files") <<<"$changed" && return 0
	if ! labels="$(plain_targets "$2")"; then
		reads="$(declared_reads "$2")" || return 0
		grep -qxFf <(tr ' ' '\n' <<<"$reads" | grep -v '^//') <<<"$changed" && return 0
		labels="$(tr ' ' '\n' <<<"$reads" | grep '^//')" || return 1
	fi
	# A label that HEAD lacks, such as a test that the patch adds, fails the query: the row runs.
	files="$(target_files $labels)" && [ -n "$files" ] || return 0
	grep -qxFf <(grep -v '^$' <<<"$files") <<<"$changed"
}

# One export of HEAD with its own bazel wrapper: the wrapper adds the output root and the shared flags.
export_head() { # <name>
	local dir="$work/$1"
	mkdir -p "$dir/tree" "$dir/bin"
	git -C "$ws" archive HEAD | tar -x -C "$dir/tree"
	# The shared flags are for the commands that run actions. A query takes none of them.
	cat >"$dir/bin/bazel" <<WRAPPER
#!/usr/bin/env bash
cmd="\$1"; shift
flags=""
case "\$cmd" in build|test|run|aquery|cquery|coverage) flags="${FAULT_BAZEL_FLAGS:-}" ;; esac
# shellcheck disable=SC2086
exec "$real_bazel" --output_user_root="$dir/root" "\$cmd" \$flags "\$@"
WRAPPER
	chmod +x "$dir/bin/bazel"
}

# The export is a git repository of its own, so that the commands that read or archive HEAD run on it.
commit_tree() { # <name>
	(cd "$work/$1/tree" && git init -q && git add -Af &&
		git -c user.name=fault -c user.email=fault@example.invalid -c core.hooksPath=/dev/null commit -qm export)
}

run_command() { # <name> <command> -> status, log at $work/<name>/log
	local dir="$work/$1"
	(cd "$dir/tree" && PATH="$dir/bin:$PATH" BUILD_WORKSPACE_DIRECTORY="$dir/tree" bash -c "$2") >"$dir/log" 2>&1
}

# Stops the Bazel server of an export, so that its output root can go.
stop_server() { # <name>
	"$real_bazel" --output_user_root="$work/$1/root" shutdown >/dev/null 2>&1 || true
}

selected() { # <patch>
	[ "${#want[@]}" -eq 0 ] && return 0
	local w
	for w in "${want[@]}"; do [ "$w" = "$1" ] && return 0; done
	return 1
}

declare -A clean_done=()
n=0
while IFS=$'\t' read -r patch regex command origin; do
	[ "$patch" = patch ] && continue
	selected "$patch" || continue
	if ! moved "$patch" "$command"; then
		echo "SKIP $patch: $since changes nothing that its targets read"
		continue
	fi
	n=$((n + 1))
	if [ -n "$list" ]; then echo "KEEP $patch"; continue; fi
	if [ -z "${clean_done[$command]:-}" ]; then
		export_head clean
		commit_tree clean
		if run_command clean "$command"; then
			clean_done[$command]=1
		elif grep -q "no such target" "$work/clean/log"; then
			# The patch adds the target that the command names (a planted test), so a clean export cannot run it.
			clean_done[$command]=1
		else
			echo "FAIL clean export: '$command' exits non-zero without a fault"
			tail -n 5 "$work/clean/log"
			failed+=("clean:$command")
			clean_done[$command]=0
		fi
		stop_server clean
		rm -rf "$work/clean"
	fi
	export_head row
	if [ -f "$ws/build/faults/$patch" ]; then
		(cd "$work/row/tree" && git apply "$ws/build/faults/$patch") || { echo "FAIL $patch: the patch does not apply"; failed+=("$patch"); stop_server row; rm -rf "$work/row"; continue; }
	fi
	commit_tree row
	if run_command row "$command"; then
		echo "FAIL $patch ($origin): the command exits 0 on the faulty export"
		failed+=("$patch")
	elif ! grep -Eq -- "$regex" "$work/row/log"; then
		echo "FAIL $patch ($origin): no output line matches '$regex'"
		tail -n 5 "$work/row/log"
		failed+=("$patch")
	else
		echo "PASS $patch ($origin)"
	fi
	stop_server row
	rm -rf "$work/row"
done <"$table"

if [ "$n" -eq 0 ] && [ -n "$since" ]; then echo "planted-fault: no row reads a file that $since changes"; exit 0; fi
if [ -n "$list" ]; then echo "planted-fault: $n rows kept"; exit 0; fi
if [ "$n" -eq 0 ]; then echo "planted-fault: no row selected" >&2; exit 1; fi
if [ "${#failed[@]}" -gt 0 ]; then
	echo "planted-fault: ${#failed[@]} of $n rows failed: ${failed[*]}"
	exit 1
fi
echo "planted-fault: all $n rows pass"
