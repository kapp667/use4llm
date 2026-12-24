"""Issue #193: project TLC state graphs onto the counter (n, k).
Usage: python3 -I project.py states <dump>   prints the sorted pairs n,k of the graph's states
       python3 -I project.py final <dump>    prints the pairs n,k of the states whose call is done
       python3 -I project.py end <tlc output> prints n,k and done or running for the last state of the trace
A state of the generated spec holds "Counter::n" :> (O_Counter1 :> v) and its call record's pc;
the judge holds n = v, k = v and pc = "Done". A generated state before the counter exists has no
value of n and is left out. A field may appear twice in a state (last.pre, then st): the last
match is the state itself."""
import re, sys

PAT = {f: re.compile(r'"Counter::%s" :> \(O_Counter1 :> (-?\d+)\)|/\\ %s = (-?\d+)' % (f, f)) for f in "nk"}


def last(pat, block):
    m = pat.findall(block)
    return None if not m else int(m[-1][0] or m[-1][1])


def blocks(text):
    return re.split(r'\nState \d+[^\n]*\n', '\n' + text)[1:]


def pc_done(block):
    m = re.findall(r'"CounterCountCall::pc" :> \(O_CounterCountCall1 :> ("?\w+"?)\)|/\\ pc = "(\w+)"', block)
    return bool(m) and (m[-1][0] == '"done"' or m[-1][1] == "Done")


kind, path = sys.argv[1], sys.argv[2]
if kind == "end":
    b = blocks(open(path).read())[-1]
    print("%s,%s %s" % (last(PAT["n"], b), last(PAT["k"], b), "done" if pc_done(b) else "running"))
    sys.exit(0)
pairs = set()
for b in blocks(open(path).read()):
    n, k = last(PAT["n"], b), last(PAT["k"], b)
    if n is None or k is None or (kind == "final" and not pc_done(b)):
        continue
    pairs.add((n, k))
print(" ".join("%d,%d" % p for p in sorted(pairs)))
