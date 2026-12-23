import collections, itertools, re, sys
def tag(code, text):
    t = text
    if code == "NAMED_CONTEXT": return None if text == "self" else "CTX_VAR"
    if code in ("NAV",): return {"ordered": "ORDERED", "set": "NAV", "single": "NAV"}[text]
    if code in ("PRE_STATE",): return "POST_EVAL"
    if code == "PARAM": return None
    if code == "INLINE_CALL": return "INLINE_CALL"
    if "ExpNavigationClassifierSource" in t or "MRValueNewLinkObject" in t or code == "ASSOCIATION_CLASS": return "ASSOC_CLASS"
    if "ExpNavigation" in t: return None
    if "OrderedSet" in t or code == "ORDERED_END": return "ORDERED"
    if code == "ENUM_TYPE" or "ExpConstEnum" in t: return "ENUM"
    if code == "POSTCONDITION": return "POST"
    if "oclIsNew" in t: return "POST_EVAL"
    if "MLinkDeletion" in t: return "UNLINK"
    if code == "AWAIT_NOT_FIRST": return "AWAIT_LOOP"
    if code == "FOR_LOOP": return "FOR"
    if code in ("GENERALIZATION", "ABSTRACT_CLASS", "UNKNOWN_MODEL_ELEMENT") or "ExpIsTypeOf" in t or "ExpAsType" in t: return "GENERAL"
    if code == "END_CONSTRAINT": return "SUBSETS"
    if code == "ENABLED_OUTSIDE_INVARIANT": return "ENABLED_NAV"
    if code == "ENABLED_OF_REFUSED_STEP": return None
    if "ExpCollect" in t or "sum(" in t or "asSet(" in t or "asSequence(" in t or "flatten(" in t: return "COLLECT"
    if "including(" in t or "excluding(" in t: return "SET_ROWS"
    if "isDefined(" in t: return "IS_DEFINED"
    if "more than one variable or a non-Set" in t: return "QUANT_COLL"
    if " at(" in t: return "SEQ_AT"
    if "abs(" in t: return "ABS"
    if "ExpIsUnique" in t: return "UNIQUE"
    if "ExpClosure" in t: return "CLOSURE"
    raise SystemExit(("untagged", code, text))
STEP = {"tp": ["FollowsCommitRule"], "or": ["PlaceTakesStock", "LinesFrozen", "ShippedStays"], "ap": ["DecisionsKept", "ClosedStays"]}
# temporal properties of the reference: the constructs of the hand-written query, read from the property text
TEMP = {"di": {"Liveliness": {"GENERAL", "SEQ_AT", "TEMPORAL"}}, "al": {"ClientsWillReturn": {"NAV"}, "ClientsWillObtain": {"NAV", "TEMPORAL"}, "InfOftenSatisfied": {"NAV", "TEMPORAL"}}, "el": {"TemporalInvariant": {"NAV", "GENERAL", "ENUM"}},
        "or": {"PlacedIsSettled": {"ENUM"}}, "ap": {"RequestIsClosed": {"ENUM"}}}
M = {"tp": "twophase", "al": "allocator", "el": "elevator", "or": "order", "ap": "approval", "di": "disruptor"}
import json
def load(m):
    need, dep, calls = collections.defaultdict(set), collections.defaultdict(set), collections.defaultdict(set)
    for l in open(f"mx/{m}.tsv"):
        f = l.rstrip("\n").split("\t")
        if f[0] == "DEP": dep[f[1]].add(f[2])
        elif len(f) == 4:
            if k := tag(f[2], f[3]): need[f[1]].add(k)
    for e in list(need) + list(dep):
        if "::" in e and e.split("::")[0] in need: dep[e].add(e.split("::")[0])
    return need, dep
def closure(need, dep, e):
    seen, todo = set(), [e]
    while todo:
        x = todo.pop()
        if x in seen: continue
        seen.add(x); todo += dep[x]
    return set().union(*(need[x] for x in seen)) if seen else set()
D = {}
for m in M:
    need, dep = load(m)
    procs = [e for e in set(need) | set(dep) if e.endswith(("::run", "::settle", "::beDecided"))]
    src = open(f"r/{m}-base/m.use").read()
    ops = {}
    for p in procs:
        for o in dep[p]:
            if "::" in o and re.search(rf"^  {o.split('::')[1]}\(.*\)\s*\n  begin\s", src, re.M):
                n = closure(need, dep, p)
                ops[o] = min([ops[o], n], key=len) if o in ops else n
    cons = src[src.index("\nconstraints"):]
    invs = {i: None for i in re.findall(r"^  inv (\w+):", cons, re.M)}
    for i in invs:
        es = [x for x in set(need) | set(dep) if x.endswith("::" + i)]
        invs[i] = set().union(*(closure(need, dep, e) for e in es))
        if i == "NoDeadlock" and m in ("tp", "di"): invs[i] |= set().union(*ops.values())
    ref = {l.split("\t")[2] for l in open(f"{sys.argv[1]}/{M[m]}/expected.tsv") if l.startswith("reference\tverdict")}
    print("   not in the reference:", M[m], sorted(set(invs) - ref))
    invs = {i: n for i, n in invs.items() if i in ref}
    steps = {}
    for s in STEP.get(m, []):
        es = [x for x in set(need) | set(dep) if x.endswith("::" + s)]
        steps[s] = set().union(*(closure(need, dep, e) for e in es)) | {"POST_EVAL"}
    if m == "el":
        for n in ops.values(): n.add("INIT_CHOICE")
    D[m] = dict(ops=ops, invs=invs, steps=steps, temp=TEMP.get(m, {}))
    allc = set().union(*ops.values(), *invs.values(), *steps.values(), *TEMP.get(m, {}).values())
    print(f"== {M[m]}: full = {len(allc)} {sorted(allc)}")
    beh = set().union(*ops.values())
    print("   actions need", len(beh), sorted(beh), "| actions", len(ops))
    for k in ("ops", "invs", "steps"):
        for e, n in sorted(D[m][k].items(), key=lambda x: len(x[1])): print(f"     {k:5} {e:32} {len(n)} {' '.join(sorted(n))}")
def score(S):
    full = [M[m] for m in M if all(n <= S for k in D[m].values() for n in k.values())]
    act = sum(n <= S for m in M for n in D[m]["ops"].values())
    # a property counts when it and at least one action are free
    pr = sum(n <= S for m in M for k in ("invs", "steps", "temp") for n in D[m][k].values())
    return full, act, pr
allc = set().union(*(n for m in M for k in D[m].values() for n in k.values()))
print("total actions", sum(len(D[m]["ops"]) for m in M), "properties", sum(len(D[m][k]) for m in M for k in ("invs", "steps", "temp")))
print("== uses (elements that hold it) per construct, models"); 
for c in sorted(allc, key=lambda c: -sum(c in n for m in M for k in D[m].values() for n in k.values())):
    a = sum(c in n for m in M for n in D[m]["ops"].values()); p = sum(c in n for m in M for k in ("invs", "steps", "temp") for n in D[m][k].values())
    print(f"  {c:12} models={sum(any(c in n for k in D[m].values() for n in k.values()) for m in M)} actions={a} properties={p}  alone={score({c})[1:]} without={score(allc - {c})}")
print("== greedy order")
S = set()
rest = set(M)
while rest:
    m = min(rest, key=lambda m: len(set().union(*(n for k in D[m].values() for n in k.values())) - S)); rest.discard(m)
    a = set().union(*(n for k in D[m].values() for n in k.values())) - S; S |= a
    print("  ", M[m], len(a), sorted(a), score(S))
S = set()
for m in ("tp", "di", "al", "ap", "or", "el"):
    add = set().union(*(n for k in D[m].values() for n in k.values())) - S
    S |= add; print("after", M[m], "+", sorted(add), "->", score(S))
