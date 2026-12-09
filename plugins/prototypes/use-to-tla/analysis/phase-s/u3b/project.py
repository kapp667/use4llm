"""Unit U3b: project TLC state graphs and traces onto the counter n.
Usage: python3 -I project.py values <dump>             prints the sorted values of n in the graph
       python3 -I project.py trace <tlc output>         prints the values of n along the error trace,
                                                        a value repeated by the next state once
A state of the generated spec holds n as "Counter::n" :> (O_Counter1 :> v); the judge holds n = v.
A generated state before the counter exists has no n and is left out. Its line last holds the
state before the step, so n is the last match in the state."""
import re, sys

N = re.compile(r'"Counter::n" :> \(O_Counter1 :> (-?\d+)\)|/\\ n = (-?\d+)')

def n_of(block):
    m = N.findall(block)  # the last one: last.pre, printed before st, holds the state before the step
    return None if not m else int(m[-1][0] or m[-1][1])

def blocks(text):
    return re.split(r'\nState \d+[^\n]*\n', '\n' + text)[1:]

kind, path = sys.argv[1], sys.argv[2]
vals = [v for v in (n_of(b) for b in blocks(open(path).read())) if v is not None]
if kind == "values":
    print(" ".join(str(v) for v in sorted(set(vals))))
else:
    print(" ".join(str(v) for i, v in enumerate(vals) if i == 0 or vals[i - 1] != v))
