import sys, re
# states.py <dump>: one line per TLC state, conjuncts joined, sorted.
txt = open(sys.argv[1]).read()
out = []
for block in re.split(r'State \d+:\n', txt)[1:]:
    out.append(' '.join(l.strip().lstrip('/\\ ').strip() for l in block.strip().splitlines()))
print('\n'.join(sorted(out)))
