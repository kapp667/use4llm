#!/usr/bin/env bash
# Claim (condition 2): `java` and `python3` come from Bazel toolchains, not from the host.
# Usage: toolchains-only.sh <bazel test targets...>   (from the repository root of the Bazel build)
# Runs on: the production Bazel build, with PATH cut down to a folder that holds only bazel, bash
#   and coreutils links.
# Pass predicate: `which java python3` finds neither on that PATH, and `bazel test` of the given
#   targets (the steps check and the plugin tests at least) exits 0. Exit 0 on pass, 1 on fail.
# Broken variant: a test that starts `java` or `python3` from PATH; it fails with
#   "command not found".
# Cannot run before W7: it needs the production build.
set -u
bin=$(mktemp -d); trap 'rm -rf "$bin"' EXIT
for t in bazel bash sh env cat ls mkdir rm cp mv ln sed grep awk tr head tail dirname basename readlink uname; do
	p=$(command -v "$t") && ln -s "$p" "$bin/$t"
done
if PATH=$bin command -v java >/dev/null || PATH=$bin command -v python3 >/dev/null; then echo "SETUP: java or python3 still on PATH"; exit 2; fi
PATH=$bin bazel test --incompatible_strict_action_env "$@" && { echo "PASS: built and tested with no host java or python3"; exit 0; }
echo "FAIL: the build needs a host java or python3"; exit 1
