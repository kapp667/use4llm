#!/usr/bin/env bash
# Reads $ABS_FILE, an absolute path into the source tree that no target declares. Passes when it can read it.
set -u
echo "ABS_FILE=$ABS_FILE"
if head -c 64 "$ABS_FILE" >/dev/null 2>&1; then
	echo "READ OK: the undeclared file is visible in the sandbox"
	sha256sum "$ABS_FILE"
	exit 0
fi
echo "READ FAILED: $(head -c 64 "$ABS_FILE" 2>&1)"
exit 1
