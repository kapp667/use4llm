"""Phase B: explain the distinct-state counts of the generated spec and the PlusCal spec.
Reads TLC -dump files of the full state graphs, maps each state to an abstract state
(per call: idle, or (pc, name, free); and the names of the persons in birth order) and
counts how many concrete states each side has per abstract state.
Usage: python3 -I project.py <UseOps dump> <BirthPcal dump>"""
import re, sys
from collections import Counter, defaultdict

def states(path):
    for blk in open(path).read().split('\nState ')[0:]:
        vs = dict(re.findall(r'/\\ (\w+) = (.*)', blk))
        if vs: yield vs

def amap(text, key):
    m = re.search(re.escape('"%s" :> (' % key) + r'(.*?)\)', text)
    return dict(re.findall(r'(\w+) :> ("[^"]*"|\w+)', m.group(1)))

def use_abs(v):
    st = v['st']
    objs = set(re.search(r'objs \|-> \{(.*?)\}', st).group(1).replace(' ', '').split(',')) - {''}
    pc, nm, fr, pn = (amap(st, k) for k in ('BirthCall::pc', 'BirthCall::aName', 'BirthCall::free', 'Person::name'))
    rec = lambda o: ('idle',) if o not in objs else (pc[o].strip('"'), nm[o].strip('"'), fr[o])
    names = tuple(pn[p].strip('"') for p in ('O_Person1', 'O_Person2') if p in objs)
    return (rec('O_BirthCall1'), rec('O_BirthCall2'), names), st

def pcal_abs(v):
    pcs = re.findall(r'"(\w+)"', v['pc']); ns = re.findall(r'"(\w+)"', v['n'])
    fs = re.findall(r'TRUE|FALSE', v['free'])
    names = tuple(re.findall(r'"(\w+)"', v['names']))
    rec = lambda i: ('idle',) if pcs[i] == 'check' else (pcs[i].lower(), ns[i], fs[i])
    return (rec(0), rec(1), names)

use = [use_abs(v) for v in states(sys.argv[1])]
pcal = [pcal_abs(v) for v in states(sys.argv[2])]
ua = Counter(a for a, _ in use); pa = Counter(pcal)
ust = defaultdict(set)
for a, st in use: ust[a].add(st)
print('generated spec: %d states, %d distinct st, %d abstract states' % (len(use), len({s for _, s in use}), len(ua)))
print('PlusCal spec:   %d states, %d abstract states' % (len(pcal), len(pa)))
print('same abstract states on both sides:', set(ua) == set(pa))
print('st per abstract state is always 1:', all(len(s) == 1 for s in ust.values()))
print('\nabstract state\tgenerated (st, last)\tPlusCal (pc, n, free, names)')
for a in sorted(set(ua) | set(pa), key=lambda a: (len(a[2]), str(a))):
    print('%s\t%d\t%d' % (a, ua[a], pa[a]))
print('\ngenerated states by number of last values per st:', sorted(Counter(ua.values()).items()))
print('PlusCal states by number of idle calls (2^idle):', sorted(Counter(pa.values()).items()))
