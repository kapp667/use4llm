"""Unit U8: the schedules USE runs and the states of USE, the generated spec and the judge.
Usage: python3 -I project.py cmds <case> <out file>  writes one USE command file that runs every
           order of the case's actions (resume only after the call starts): each order starts from
           reset and a new buffer b, and queries the state after each action. Every USE run is a
           prefix of such an order once refused resumes and puts past the producer's bound are
           dropped, so the prefixes reach every state USE can reach.
       python3 -I project.py use <case> <USE transcript>     the states USE printed
       python3 -I project.py tlc <case> <state graph dump>   the states of a TLC graph, generated
           or judge, in which the call is at its start, at an await or done: the comparison rule
           of the U8 spec, as USE runs a call atomically through labels and through awaits that hold
Case loop: consume() and put(), state n,got,puts,started. Case if: guarded() and put(), state
n,log,puts. Each prints the distinct states, sorted, separated by spaces."""
import itertools, re, sys

CASES = {
    "loop": (("n", "got", "puts", "started"), "consume", {"!b.put()": 3, "!b.consume()": 1, "resume 1": 3}),
    "if": (("n", "log", "puts"), "guarded", {"!b.put()": 1, "!b.guarded()": 1, "resume 1": 2}),
}
AT = {"Undef", "S", "Aw", "Await1", "Done", "done"}  # start, await, end; judge and generated names


def orders(acts, call):
    pool = [a for a, k in acts.items() for _ in range(k)]
    for p in sorted(set(itertools.permutations(pool))):
        if p.index(call) < min((i for i, a in enumerate(p) if a.startswith("resume")), default=len(p)):
            yield p


def show(states):
    print(" ".join(",".join(map(str, t)) for t in sorted(states)))


kind, case = sys.argv[1], sys.argv[2]
names, op, acts = CASES[case]
query = "?Sequence{%s}" % ", ".join("b." + v for v in names)
if kind == "cmds":
    n = 0
    with open(sys.argv[3], "w", newline="\n") as f:
        for p in orders(acts, "!b.%s()" % op):
            n += 1
            f.write("reset\n!create b : Buf\n%s\n" % query)
            for a in p:
                f.write("%s\n%s\n" % (a, query))
    print(n)
elif kind == "use":
    num = r"(-?\d+)" + r",(-?\d+)" * (len(names) - 1)
    show({tuple(map(int, m)) for m in re.findall(r"-> Sequence\{%s\}" % num, open(sys.argv[3]).read())})
else:
    states = set()
    for b in re.split(r"\nState \d+[^\n]*\n", "\n" + open(sys.argv[3]).read())[1:]:
        st = re.search(r"^/\\ st = (.*)$", b, re.M)
        if st:  # generated: the state after the step is the line st
            s = st.group(1)
            v = [re.search(r'"Buf::%s" :> \(O_Buf1 :> (-?\d+)\)' % a, s) for a in names]
            pc = re.search(r'"Buf%sCall::pc" :> \(O_Buf%sCall1 :> "?(\w+)"?\)' % ((op.capitalize(),) * 2), s)
        else:  # judge
            v = [re.search(r"^/\\ %s = (-?\d+)" % a, b, re.M) for a in names]
            pc = re.search(r'c \|-> "(\w+)"', b)
        if None not in v and pc and pc.group(1) in AT:
            states.add(tuple(int(m.group(1)) for m in v))
    show(states)
