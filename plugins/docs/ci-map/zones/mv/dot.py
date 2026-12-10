#!/usr/bin/env python3
"""One Graphviz file per script of actions.tsv that has more than three actions.

Usage: dot.py <actions.tsv> <out dir>
Nodes are the script's actions, labelled with the program and the measured seconds. A solid edge
A -> B means B reads a path that A writes (a hidden dependency through a file or a folder:
"dir/* (N files)" items match any path under dir). A dotted edge is the order in which the
script ran them, so the graph also shows what a parallel Maven layout must keep in sequence.
"""
import collections, csv, os, re, sys

src, out = sys.argv[1:3]
rows = list(csv.DictReader(open(src), delimiter='\t'))
by = collections.defaultdict(list)
for r in rows:
    by[r['script']].append(r)


def items(field):
    if field in ('', '-'):
        return []
    return [re.sub(r'/\* \(\d+ files\)$', '', x) for x in field.split(',')]


def touches(w, r):
    return w == r or r.startswith(w + '/') or w.startswith(r + '/')


for script, acts in by.items():
    if len(acts) <= 3:
        continue
    name = script.replace('/', '_').lstrip('.') + '.dot'
    lines = ['digraph "%s" {' % script, '  rankdir=LR; node [shape=box, fontsize=10];']
    for i, a in enumerate(acts):
        label = '%s\\n%s s' % (a['action'].split(' ', 1)[0].split('#')[-1] + ' ' +
                              a['action'].split(' ', 1)[-1], a['seconds'])
        lines.append('  a%d [label="%s", tooltip="%s"];' % (i, label, a['target']))
    for i, a in enumerate(acts):
        for j, b in enumerate(acts):
            if i != j and any(touches(w, r) for w in items(a['writes']) for r in items(b['reads'])):
                lines.append('  a%d -> a%d;' % (i, j))
        if i + 1 < len(acts):
            lines.append('  a%d -> a%d [style=dotted, arrowhead=none];' % (i, i + 1))
    lines.append('}')
    open(os.path.join(out, name), 'w').write('\n'.join(lines) + '\n')
    print(name, len(acts))
