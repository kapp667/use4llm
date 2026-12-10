"""Write a copy of a USE model with @tla annotations added.

Usage: python3 -I annotate.py <model.use> <out.use> (<anchor> <keys>)...

Each <keys> (such as objects="2", step="new") goes into a @tla(...) line put before the first
line that starts with <anchor>, after leading blanks, with that line's indent. When the line
before it is already a @tla(...) annotation, the keys join it, since USE keeps one annotation
per name on an element. Line endings are kept.
"""
import sys

src, dst, pairs = sys.argv[1], sys.argv[2], sys.argv[3:]
text = open(src, newline='').read()
nl = '\r\n' if '\r\n' in text else '\n'
lines = text.split(nl)
for anchor, keys in zip(pairs[0::2], pairs[1::2]):
    at = [i for i, line in enumerate(lines) if line.strip().startswith(anchor)]
    if not at:
        sys.exit(f"{src}: no line starts with {anchor!r}")
    i = at[0]
    line = lines[i]
    if i > 0 and lines[i - 1].strip().startswith('@tla(') and lines[i - 1].rstrip().endswith(')'):
        lines[i - 1] = lines[i - 1].rstrip()[:-1] + ', ' + keys + ')'
    else:
        lines.insert(i, line[:len(line) - len(line.lstrip())] + '@tla(' + keys + ')')
open(dst, 'w', newline='').write(nl.join(lines))
