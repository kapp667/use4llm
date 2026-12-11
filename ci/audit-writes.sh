#!/usr/bin/env bash
# List every file that a Maven build writes outside a target/ folder.
# Usage: ci/audit-writes.sh [maven argument]...  runs ./mvnw -B -P checks <arguments> verify under
#                                                strace -f, then reads its trace
#        ci/audit-writes.sh --trace FILE         reads a trace recorded with the strace options below
# A write is an open for writing, a creat, a mkdir, or the target of a rename, link or symlink.
# Allowed outside a target/ folder: the local Maven repository ~/.m2, the steps store
# ~/.cache/tla-plugin-steps, /dev, /proc, the per-process files that each JVM keeps in
# /tmp/hsperfdata_<user>, and the uniquely named temporary files of the Maven JVM in /tmp.
# Prints each other path once and exits 1. Exits 0 when there is none. Exits 2 when strace is
# missing, the build fails, or the trace is missing or holds no write.
# Run on demand only: strace slows the build. Do not pass clean, which deletes the trace.
set -euo pipefail

if [ "${1:-}" = --trace ]; then
	trace="${2:?usage: ci/audit-writes.sh --trace FILE}"
	[ -s "$trace" ] || { echo "audit-writes: missing input: the trace $trace" >&2; exit 2; }
else
	cd "$(dirname "${BASH_SOURCE[0]}")/.."
	command -v strace >/dev/null || { echo "audit-writes: missing input: strace is not installed" >&2; exit 2; }
	mkdir -p target
	trace=target/audit-writes.trace
	strace -f -qq -y -e signal=none -e status=successful \
		-e trace=open,openat,creat,mkdir,mkdirat,rename,renameat,renameat2,link,linkat,symlink,symlinkat,chdir \
		-o "$trace" ./mvnw -B -P checks "$@" verify ||
		{ echo "audit-writes: the build failed, so its trace is not a whole build" >&2; exit 2; }
fi

python3 -I - "$trace" "$HOME" <<'EOF'
import os
import re
import sys

trace, home = sys.argv[1], sys.argv[2]
ALLOWED = (home + "/.m2/", home + "/.cache/tla-plugin-steps/", "/dev/", "/proc/", "/tmp/hsperfdata_",
	# The Maven JVM's own temporary files. Each name is unique within one process, so two
	# modules never write the same file. .mvn/jvm.config cannot move them under a target/
	# folder, because no target/ folder exists when that JVM starts.
	"/tmp/plexus-java_jpms-",  # maven-compiler-plugin's module-name extractor
	"/tmp/surefire-",  # Surefire's and Failsafe's deferred fork output
	"/tmp/scatterzipfragment")  # the jar archiver's zip fragments
MAVEN_TMP = re.compile(r"/tmp/\d+$")  # the Maven JVM's numbered temporary files
LINE = re.compile(r"^(\d+)\s+(\w+)\((.*)\)\s+=\s+(\d+)(?:<(.*)>)?$")
# A path argument, with the folder of its dirfd when strace -y decoded one.
ARG = re.compile(r'(?:(?:AT_FDCWD|\d+)<([^>]*)>, )?"((?:[^"\\]|\\.)*)"')
OPENS = {"open", "openat", "creat"}
DEST = {"mkdir", "mkdirat", "rename", "renameat", "renameat2", "link", "linkat", "symlink", "symlinkat"}

pending, cwd, outside = {}, {}, set()
writes = 0
with open(trace, encoding="utf-8", errors="replace") as fh:
	for raw in fh:
		raw = raw.rstrip("\n")
		pid, _, rest = raw.partition(" ")
		if rest.endswith("<unfinished ...>"):
			pending[pid] = rest[: -len("<unfinished ...>")].rstrip()
			continue
		resumed = re.match(r"\s*<\.\.\. \w+ resumed>(.*)$", rest)
		if resumed:
			rest = pending.pop(pid, "") + resumed.group(1)
		m = LINE.match(pid + " " + rest.strip())
		if not m:
			continue
		call, args, ret_path = m.group(2), m.group(3), m.group(5)
		here = re.search(r"AT_FDCWD<([^>]*)>", args)
		if here:
			cwd[pid] = here.group(1)
		pairs = ARG.findall(args)
		if call == "chdir" and pairs:
			p = pairs[0][1]
			cwd[pid] = p if p.startswith("/") else (os.path.join(cwd[pid], p) if pid in cwd else None)
			continue
		if call in OPENS:
			if call != "creat" and not re.search(r"O_WRONLY|O_RDWR|O_CREAT", args):
				continue
			path = ret_path or (pairs[0][1] if pairs else "")
		elif call in DEST and pairs:
			base, path = pairs[-1]
			if not path.startswith("/") and (base or cwd.get(pid)):
				path = os.path.join(base or cwd[pid], path)
		else:
			continue
		writes += 1
		path = os.path.normpath(path) if path.startswith("/") else path
		if "/target/" in "/" + path + "/" or path.startswith(ALLOWED) or MAVEN_TMP.match(path):
			continue
		outside.add(path)

if writes == 0:
	print("audit-writes: the trace %s holds no write" % trace, file=sys.stderr)
	sys.exit(2)
for path in sorted(outside):
	print(path)
if outside:
	print("audit-writes: %d paths outside a target/ folder, among %d writes" % (len(outside), writes), file=sys.stderr)
	sys.exit(1)
print("audit-writes: each of %d writes is under a target/ folder or allowed" % writes)
EOF
