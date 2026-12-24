#!/usr/bin/env python3
"""Usage: strace-rw.py <strace file> <worktree> <marker regex>...
The strace has no clone events, so a window is the run of lines from the execve that matches
a marker up to the execve of the next marker, the markers matched in the order given. The executions it windows run one after another.
Prints per window the worktree files read and written, folded to their first three levels."""
import os, re, sys
f, wt, marks = sys.argv[1], sys.argv[2].rstrip("/") + "/", [re.compile(m) for m in sys.argv[3:]]
cur, out = None, {}
for line in open(f, errors="replace"):
    if "execve(" in line and len(out) < len(marks) and marks[len(out)].search(line.split("execve(", 1)[1][:300]):
        cur = marks[len(out)].pattern; out[cur] = (set(), set())
    m = re.search(r'openat\([^"]*"([^"]+)", ([A-Z_|]+)', line)
    if cur and m and os.path.normpath(m[1]).startswith(wt):
        rel = os.path.normpath(m[1])[len(wt):] if os.path.normpath(m[1]).startswith(wt) else m[1][len(wt):]
        rel = "/".join(rel.split("/")[:4]) + ("/..." if rel.count("/") > 3 else "")
        out[cur][1 if re.search(r"O_(WRONLY|RDWR|CREAT)", m[2]) else 0].add(rel)
for k, (r, w) in out.items():
    print(f"== {k}\nreads: {'; '.join(sorted(r - w))}\nwrites: {'; '.join(sorted(w))}")
