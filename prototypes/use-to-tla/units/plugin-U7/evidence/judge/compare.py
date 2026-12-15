"""Compares the full states of the n-2 judge and of the generated Choice spec, from TLC's -dump files.
A state is (x, held, pc of the first worker, pc of the second), workers ordered by name."""
import re, sys

def states(path):
    text = open(path).read()
    out = set()
    for block in re.split(r"State \d+:\n", text)[1:]:
        out.add(re.sub(r"\s+", " ", block.strip()))
    return out

def norm(s):
    return s.replace("Pool_1", "").replace("Worker_1", "1").replace("Worker_2", "2")

def judge_key(b):
    x = re.search(r"/\\ x = (-?\d+)", b).group(1)
    held = re.search(r"/\\ held = (\{[^}]*\})", b).group(1)
    pc = re.search(r'/\\ pc = <<"(\w+)", "(\w+)">>', b).groups()
    return (x, held) + pc

def gen_key(b):
    x = re.search(r"/\\ Pool_x = \(Pool_1 :> (-?\d+)\)", b).group(1)
    held = re.search(r"/\\ Pool_held = \(Pool_1 :> (\{[^}]*\})\)", b).group(1)
    pc = re.search(r'/\\ Worker_run_pc = \(Worker_1 :> "(\w+)" @@ Worker_2 :> "(\w+)"\)', b).groups()
    return (x, held) + pc

j = {judge_key(b) for b in states(sys.argv[1])}
g = {gen_key(b) for b in states(sys.argv[2])}
for k in sorted(j | g):
    print(("both " if k in j and k in g else "judge" if k in j else "gen  "), k)
print(f"judge={len(j)} generated={len(g)} equal={j == g}")
sys.exit(0 if j == g else 1)
