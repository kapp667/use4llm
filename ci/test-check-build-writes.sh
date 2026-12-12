#!/usr/bin/env bash
# Tests ci/check-build-writes.sh and ci/check-surefire-reports.py on a scratch repository: a clean
# build passes, and each planted leftover or missing report fails.
set -euo pipefail

ci="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT
repo="$work/repo"
export HOME="$work/home" BUILD_TMP="$work/tmp"
mkdir -p "$repo/m/src/test/java/a" "$HOME" "$BUILD_TMP"
git -C "$repo" init -q
printf 'target/\nmaven.log\n' >"$repo/.gitignore"
cat >"$repo/m/pom.xml" <<'EOF'
<project xmlns="http://maven.apache.org/POM/4.0.0"><artifactId>m</artifactId></project>
EOF
printf 'package a;\npublic class OneTest extends junit.framework.TestCase {}\n' >"$repo/m/src/test/java/a/OneTest.java"
printf 'package a;\npublic class TestHelper {}\n' >"$repo/m/src/test/java/a/TestHelper.java"
git -C "$repo" add -A
git -C "$repo" -c user.name=t -c user.email=t@t commit -q -m base
marker="$work/marker"
touch -d '1 minute ago' "$marker"
mkdir -p "$repo/m/target/surefire-reports"
touch "$repo/m/target/surefire-reports/TEST-a.OneTest.xml" "$BUILD_TMP/hsperfdata_x" "$BUILD_TMP/123"

failures=0
expect() {  # expect <exit code> <case> <command>...
	local want="$1" name="$2" got=0
	shift 2
	(cd "$repo" && "$@") >"$work/out" 2>&1 || got=$?
	if [ "$got" -eq "$want" ]; then
		echo "ok   $name"
	else
		echo "FAIL $name: exit $got, expected $want"
		cat "$work/out"
		failures=1
	fi
}
writes() { bash "$ci/check-build-writes.sh" "$marker" ':!maven.log'; }
reports() { python3 -I "$ci/check-surefire-reports.py"; }

expect 0 "a clean build passes" writes
expect 0 "every test class wrote a report" reports
touch "$repo/maven.log" "$repo/m/scratch.csv"
expect 1 "an untracked file fails" writes
rm "$repo/m/scratch.csv"
echo changed >>"$repo/m/pom.xml"
expect 1 "a changed tracked file fails" writes
git -C "$repo" checkout -q -- m/pom.xml
mkdir -p "$HOME/.java/.userPrefs/org/tzi/use"
expect 1 "the USE preferences under HOME fail" writes
rm -rf "$HOME/.java"
mkdir -p "$BUILD_TMP/tla-tlc1/meta"
touch "$BUILD_TMP/tla-tlc1/meta/x"
expect 1 "a leftover in tmp fails" writes
rm -rf "$BUILD_TMP/tla-tlc1"
expect 0 "the clean build passes again" writes
expect 2 "a missing marker refuses" bash "$ci/check-build-writes.sh" "$work/none"
rm "$repo/m/target/surefire-reports/TEST-a.OneTest.xml"
expect 1 "a test class with no report fails" reports
rm -rf "$repo/m/target"
expect 2 "no built module refuses" reports

[ "$failures" -eq 0 ] || exit 1
echo "test-check-build-writes: all cases pass"
