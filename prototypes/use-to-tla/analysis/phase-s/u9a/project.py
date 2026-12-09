"""Unit U9a: the schedules USE runs and the states of USE, the generated spec and the judge.
Usage: python3 -I project.py cmds <case> <out file>  writes one USE command file that runs every
           sequence of `step` commands of the case's length over the case's processes: each sequence
           starts from reset and the init operation, and lists the processes and queries the
           counter after each step. A sequence's prefixes reach every state within that many
           steps, and the length covers every state of the judge.
       python3 -I project.py use <case> <USE transcript>     the states USE printed
       python3 -I project.py tlc <case> <state graph dump>   every state of a TLC graph, generated
           or judge, with pc and the local of each process (the local only once assigned: USE
           leaves a declared variable undefined until then, PlusCal starts it at 0)
       add "nolocal" after tlc to leave the local out, as USE does not show a process's locals.
A state prints as the counter's attributes, then pc of each process, then its local, if the case
has one; the processes are the instances of Inc in name order. Each prints the distinct states,
sorted, separated by spaces."""
import itertools, re, sys

# case: (counter attributes, local or None, the labels at which the local is not yet assigned,
#        the label of the step that a blocked await stops, steps per schedule, processes,
#        what an undefined local of the generated spec reads as: "-", or the judge's initial value
#        when the body jumps back to the label before the first assignment, so that no label
#        tells whether the local is assigned yet)
CASES = {
    "race": (("n",), "t", {"Read"}, None, 4, 2, "-"),
    "locked": (("n", "free"), "t", {"Acq", "Read"}, "Acq", 8, 2, "-"),
    "loop": (("n",), "k", {"Start"}, None, 8, 2, "-"),
    "await": (("n", "free"), None, set(), "W", 3, 1, "-"),
    "goto": (("n",), "k", set(), None, 10, 1, "0"),
}


def norm(v):
    v = v.strip().strip('"')
    return {"TRUE": "true", "FALSE": "false", "done": "Done", "Undef": "-"}.get(v, v)


def show(states):
    print(" ".join(",".join(t) for t in sorted(states)))


def fun(text, key):
    """The values of the TLC function under key in a generated state, by object, in object order."""
    m = re.search(r'"%s" :> \(([^()]*)\)' % re.escape(key), text) or re.search(r'"%s" :> ([^@\]]*)' % re.escape(key), text)
    return [norm(x.split(":>")[1]) for x in m.group(1).split("@@")] if m else None


kind, case = sys.argv[1], sys.argv[2]
attrs, local, unset, awaitLabel, length, procs, undef = CASES[case]
query = "?Tuple{%s}" % ", ".join("%s = Counter.allInstances()->any(true).%s" % (a, a) for a in attrs)
if kind == "cmds":
    n = 0
    with open(sys.argv[3], "w", newline="\n") as f:
        for p in itertools.product(["Inc%d" % (i + 1) for i in range(procs)], repeat=length):
            n += 1
            f.write("reset\n!create w : World\n!w.setup()\nstep\n%s\n" % query)
            for a in p:
                f.write("step %s\nstep\n%s\n" % (a, query))
    print(n)
elif kind == "use":
    states, pcs = set(), {}
    for line in open(sys.argv[3]):
        m = re.match(r"Process (\w+) (?:at label (\w+)|(blocked at await)|(is done))\.", line)
        if m:
            pcs[m.group(1)] = m.group(2) or (awaitLabel if m.group(3) else "Done")
        m = re.match(r"-> Tuple\{(.*)\} :", line)
        if m:
            vals = dict(kv.split("=", 1) for kv in m.group(1).split(","))
            states.add(tuple(norm(vals[a]) for a in attrs) + tuple(pcs[p] for p in sorted(pcs)))
    show(states)
else:
    nolocal = len(sys.argv) > 4 and sys.argv[4] == "nolocal"
    states = set()
    for b in re.split(r"\nState \d+[^\n]*\n", "\n" + open(sys.argv[3]).read())[1:]:
        st = re.search(r"^/\\ st = (.*)$", b, re.M)
        if st:  # generated: the objects' attributes in the line st
            s = st.group(1)
            if fun(s, "Inc::pc") is None or "Undef" in str(fun(s, "Counter::n")):
                continue
            vals = [fun(s, "Counter::" + a)[0] for a in attrs]
            pc, loc = fun(s, "Inc::pc"), [undef if x == "-" else x for x in fun(s, "Inc::" + local)] if local else []
        else:  # judge
            g = lambda v: re.search(r"^/\\ %s = (.*)$" % v, b, re.M).group(1)
            vals = [norm(g(a)) for a in attrs]
            pc = [norm(x) for x in re.findall(r'\|-> ("\w+")', g("pc"))]
            loc = [norm(x) for x in re.findall(r"\|-> (-?\w+)", g(local))] if local else []
            loc = ["-" if pc[i] in unset else loc[i] for i in range(len(loc))]
        states.add(tuple(vals) + tuple(pc) + (() if nolocal else tuple(loc)))
    show(states)
