#!/usr/bin/env python3
"""Per-mojo wall time from a GitHub Actions Maven log (timestamped lines).
Usage: mojo_times.py <log> [module...]  Prints module, mojo, seconds (to the next mojo or module start)."""
import re, sys
from datetime import datetime
ts = lambda s: datetime.strptime(s[:26], "%Y-%m-%dT%H:%M:%S.%f")
ev = []
for line in open(sys.argv[1], encoding="utf-8", errors="replace"):
    m = re.match(r"(\S+Z) \[INFO\] (?:--- (\S+) \((\S+)\) @ (\S+) ---|Building (\S+) \S+ +\[|Reactor Summary)", line)
    if m:
        ev.append((ts(m.group(1)), m.group(4) or m.group(5) or "END", (m.group(2) + " (" + m.group(3) + ")") if m.group(2) else None))
mods = set(sys.argv[2:])
for (t, mod, mojo), (t2, _, _) in zip(ev, ev[1:]):
    if mojo and (not mods or mod in mods):
        print("%s\t%s\t%.1f" % (mod, mojo, (t2 - t).total_seconds()))
