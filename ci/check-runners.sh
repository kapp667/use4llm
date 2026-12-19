#!/usr/bin/env bash
# Checks that every action of a Bazel log ran in the Linux sandbox or came from a cache (U6, K3).
# Usage: ci/check-runners.sh [<log>...]   (default: $RUNNER_TEMP/build.log and $RUNNER_TEMP/test.log)
# Each process summary line of a log names the runner of every action. A runner other than linux-sandbox, internal,
# disk cache hit and action cache hit fails the check with exit 1. Javac runs as a worker under the default list, so a
# worker here shows a sandbox flag that was removed.
set -uo pipefail

if [ "$#" -eq 0 ]; then
	set -- "${RUNNER_TEMP:?RUNNER_TEMP is not set}/build.log" "${RUNNER_TEMP}/test.log"
fi

check_runners() {
	local log=$1 line names bad
	# Bazel writes "1 process:" for one action and "N processes:" for more.
	line=$(grep -E '^INFO: .*process(es)?: ' "$log" | tail -n 1)
	if [ -z "$line" ]; then
		# A run with no action at all prints no summary line.
		if grep -Eq 'Build completed.*, 0 total actions' "$log"; then return 0; fi
		echo "$log: no process summary line" >&2
		return 1
	fi
	names=$(sed -E -e 's/.*process(es)?: //' -e 's/\.$//' -e 's/([0-9]),([0-9])/\1\2/g' <<<"$line" |
		tr ',' '\n' | sed -E -e 's/^ *[0-9]+ //' -e 's/ *$//')
	bad=$(grep -Evx 'linux-sandbox|internal|disk cache hit|action cache hit' <<<"$names" || true)
	if [ -n "$bad" ]; then
		echo "$log: actions ran outside the Linux sandbox: $bad" >&2
		return 1
	fi
}

status=0
for log in "$@"; do
	check_runners "$log" || status=1
done
exit "$status"
