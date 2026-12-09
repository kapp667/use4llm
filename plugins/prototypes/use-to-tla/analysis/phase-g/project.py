"""Phase G, unit G1: explain the distinct-state counts of the generated spec and the PlusCal spec.
Reads TLC -dump files of both state graphs and maps each state to an abstract state: the
balances a and b, the lock count when the model has one, and the multiset of callers, each
idle or (pc, amount, t). A generated state before the bank exists maps to "no bank".
Usage: python3 -I project.py <UseOps dump> <PlusCal dump>"""
import re, sys
from collections import Counter, defaultdict

def states(path):
    seen = set()
    for blk in open(path).read().split('\nState ')[1:]:
        vs = dict(re.findall(r'/\\ (\w+) = (.*)', blk))
        key = tuple(sorted(vs.items()))
        if vs and key not in seen:
            seen.add(key); yield vs

def amap(st, key):
    m = re.search(re.escape('"%s" :> (' % key) + r'(.*?)\)', st)
    return dict(re.findall(r'(\w+) :> ("[^"]*"|-?\w+)', m.group(1))) if m else None

def use_abs(st):
    objs = set(re.search(r'objs \|-> \{(.*?)\}', st).group(1).replace(' ', '').split(',')) - {''}
    if 'O_Bank1' not in objs:
        return ('no bank',)
    a, b, h = (amap(st, 'Bank::' + k) for k in ('a', 'b', 'holders'))
    pc, am, t = (amap(st, 'BankTransferCall::' + k) for k in ('pc', 'amount', 't'))
    def rec(o):
        p = pc[o].strip('"')
        return ('idle',) if o not in objs or p in ('Undef', 'done') else (p, int(am[o]), int(t[o]))
    return (int(a['O_Bank1']), int(b['O_Bank1']), int(h['O_Bank1']) if h else None,
            tuple(sorted(rec('O_BankTransferCall%d' % i) for i in (1, 2))))

def pcal_abs(v):
    pcs = re.findall(r'"(\w+)"', v['pc'])
    am = [int(x) for x in re.findall(r'-?\d+', v['amount'])]
    t = [int(x) for x in re.findall(r'-?\d+', v['t'])]
    rec = lambda i: ('idle',) if pcs[i] == 'Entry' else (pcs[i].lower(), am[i], t[i])
    return (int(v['a']), int(v['b']), int(v['holders']) if 'holders' in v else None,
            tuple(sorted(rec(i) for i in (0, 1))))

use = [(use_abs(v['st']), v['st']) for v in states(sys.argv[1])]
pcal = [pcal_abs(v) for v in states(sys.argv[2])]
ua = Counter(a for a, _ in use); pa = Counter(pcal)
ust = defaultdict(set)
for a, st in use: ust[a].add(st)
shared = set(ua) - {('no bank',)}
print('generated spec: %d states (st, last), %d distinct st, %d abstract states' % (len(use), len({s for _, s in use}), len(ua)))
print('PlusCal spec:   %d states, %d abstract states' % (len(pcal), len(pa)))
print('abstract states only in the generated spec:', sorted(set(ua) - set(pa), key=str))
print('abstract states only in the PlusCal spec:', sorted(set(pa) - set(ua), key=str))
print('same abstract states once the bank exists:', shared == set(pa))
print('generated: distinct st per abstract state:', sorted(Counter(len(s) for s in ust.values()).items()))
print('generated: states (st, last) per abstract state:', sorted(Counter(ua.values()).items()))
print('distinct st equal PlusCal states in every shared abstract state:', all(len(ust[a]) == pa[a] for a in pa))
print('PlusCal: states per abstract state:', sorted(Counter(pa.values()).items()))
