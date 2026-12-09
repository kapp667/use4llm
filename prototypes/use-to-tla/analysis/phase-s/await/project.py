"""Unit await: the schedules USE runs and the states of USE, the generated spec and the judge.
Usage: python3 -I project.py cmds <length> <out file>  writes one USE command file that runs every
           schedule of that length: each starts from reset and a new buffer b, then takes actions
           among !b.put(), !b.take() (two at most, as the pool of take has two records) and resume K
           (K at most the number of takes so far), and queries (n, started, got) after each one.
       python3 -I project.py use <USE transcript>     the states USE printed
       python3 -I project.py tlc <state graph dump>   the states of a TLC graph, generated or judge
Each prints the distinct states as n,started,got, sorted, separated by spaces. A generated state
before the buffer exists has no n and is left out; its line last holds the state before the
step, so a value is the last match in the state."""
import itertools, re, sys

Q = "?Sequence{b.n, b.started, b.got}"
ACTS = ["!b.put()", "!b.take()", "resume 1", "resume 2"]


def schedules(length):
    for s in itertools.product(range(len(ACTS)), repeat=length):
        takes = 0
        for a in s:
            takes += a == 1
            if takes > 2 or a >= 2 and a - 1 > takes:
                break
        else:
            yield s


def show(states):
    print(" ".join(",".join(map(str, t)) for t in sorted(states)))


kind = sys.argv[1]
if kind == "cmds":
    n = 0
    with open(sys.argv[3], "w", newline="\n") as f:
        for s in schedules(int(sys.argv[2])):
            n += 1
            f.write("reset\n!create b : Buffer\n%s\n" % Q)
            for a in s:
                f.write("%s\n%s\n" % (ACTS[a], Q))
    print(n)
elif kind == "use":
    show({tuple(map(int, m)) for m in re.findall(r"-> Sequence\{(-?\d+),(-?\d+),(-?\d+)\}", open(sys.argv[2]).read())})
else:
    states = set()
    for b in re.split(r"\nState \d+[^\n]*\n", "\n" + open(sys.argv[2]).read())[1:]:
        v = []
        for a in ("n", "started", "got"):
            m = re.findall(r'"Buffer::%s" :> \(O_Buffer1 :> (-?\d+)\)|/\\ %s = (-?\d+)' % (a, a), b)
            v.append(None if not m else int(m[-1][0] or m[-1][1]))
        if None not in v:
            states.add(tuple(v))
    show(states)
