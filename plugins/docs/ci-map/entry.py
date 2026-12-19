#!/usr/bin/env python3
"""entry-points.tsv: for each script of map.tsv, its entry alone (the command its first action runs,
as a skill or CI step runs it) and its entry under Maven (the target the zone study gave).
Usage: entry.py <map.tsv> > entry-points.tsv"""
import csv, sys
csv.field_size_limit(1 << 30)
rows = list(csv.DictReader(open(sys.argv[1]), delimiter='\t', quoting=csv.QUOTE_NONE))
print('script\tzone\tprototype\tactions\talone\tunder_maven')
done = {}
for r in rows:
    done.setdefault(r['script'], []).append(r)
for s, rs in done.items():
    r = rs[0]
    targets = sorted({x['target'] for x in rs})
    detail = r['target_detail'].replace('\t', ' ')[:160]
    print('\t'.join([s, r['zone'], r['prototype'], str(len(rs)), r['command'].replace('\t', ' ')[:160],
                     '/'.join(targets) + ': ' + detail]))
