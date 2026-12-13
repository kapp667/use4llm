#!/usr/bin/env bash
# Runs every row of build/faults/faults.tsv on its own export of HEAD (U6, B21).
# Usage: bazel run --config=ci //build/faults:all [-- <patch name>...]   (no name selects every row)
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
want=("$@")
failed=()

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
	n=$((n + 1))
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

if [ "$n" -eq 0 ]; then echo "planted-fault: no row selected" >&2; exit 1; fi
if [ "${#failed[@]}" -gt 0 ]; then
	echo "planted-fault: ${#failed[@]} of $n rows failed: ${failed[*]}"
	exit 1
fi
echo "planted-fault: all $n rows pass"
