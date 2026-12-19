#!/usr/bin/env python3
"""Repository files read and written by each sequential action of one strace -f log.

Usage: rw_from_strace.py <strace file> <repo root> <marker regex>...
The log is cut at each execve whose argv matches the next marker, in order, so it fits scripts that run their
actions one after another (skill-checks.sh's run()). Paths under the repo are printed relative to it and folded
to their folder with `/*` when a folder holds more than 3 of them; paths elsewhere are folded to a short tag
($TMP, $USE_HOME, ~/.m2, JDK, /proc|/sys|/etc). Output: marker, reads, writes (tab separated).
"""
import os
import re
import sys
import tempfile

TMP = os.path.join(tempfile.gettempdir(), "")

log, root, markers = sys.argv[1], os.path.realpath(sys.argv[2]), [re.compile(m) for m in sys.argv[3:]]
OPEN = re.compile(r'openat\([^,]+, "([^"]+)", ([A-Z_|]+)[^)]*\) = (\d+)')
EXEC = re.compile(r'execve\("[^"]+", \[(.*?)\]')
home = os.path.expanduser("~")


def tag(p):
	p = os.path.normpath(p)
	if p.startswith(root + "/"):
		return os.path.relpath(p, root)
	for prefix, t in ((TMP, "$TMP"), (home + "/.cache/use4llm-gate/use", "$USE_HOME"), (home + "/.m2", "~/.m2"),
			("/usr/lib/jvm", "JDK"), ("/opt/java", "JDK"), ("/proc", "/proc"), ("/sys", "/sys"), ("/etc", "/etc"),
			("/usr", "/usr"), ("/lib", "/usr"), (home + "/.local", "/usr")):
		if p.startswith(prefix):
			return t
	return None


def fold(paths):
	by_dir = {}
	for p in paths:
		by_dir.setdefault(os.path.dirname(p) if "/" in p else p, set()).add(p)
	out = []
	for d, ps in sorted(by_dir.items()):
		out.extend([d + "/*"] if len(ps) > 3 and not d.startswith("$") else sorted(ps))
	return ",".join(sorted(set(out)))


cur, acc, i = None, {}, 0
for line in open(log, encoding="utf-8", errors="replace"):
	m = EXEC.search(line)
	if m and i < len(markers) and markers[i].search(m.group(1)):
		cur = markers[i].pattern
		acc[cur] = (set(), set())
		i += 1
		continue
	m = OPEN.search(line)
	if m and cur:
		t = tag(m.group(1))
		if t and not t.startswith(".git/") and not t.endswith((".pyc", "__pycache__")):
			acc[cur][1 if re.search(r"O_WRONLY|O_RDWR|O_CREAT", m.group(2)) else 0].add(t)
for k, (r, w) in acc.items():
	print("%s\t%s\t%s" % (k, fold(r - w), fold(w)))
