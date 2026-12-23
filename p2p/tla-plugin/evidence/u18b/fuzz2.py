"""Random differential check of the TLA+ plugin's undefined values and preconditions against USE.

usage: fuzz2.py USE_HOME TLC_JAR WORK SEED INVARIANTS DEPTH STATEMENTS   (absolute paths)

One model per seed. USE's `check` judges each invariant in the initial state and after one call. The generated spec is
run by TLC with one probe per invariant in the same two states. A probe that stops TLC is dropped and counted as loud.
  SILENT  the spec says TRUE where USE does not say OK
  ALARM   the spec says not TRUE where USE says OK
  LOUD    TLC stops with an error; loud-ok counts those where USE says OK
Exit 1 on SILENT, ALARM or a state mismatch, 2 when no spec was generated.
"""
import os, random, re, shutil, subprocess, sys
HOME, JAR, WORK = sys.argv[1:4]
seed, NI, D, BD = map(int, sys.argv[4:8])
rnd = random.Random(seed)
pick = rnd.choice
n_ = [0]
QUERY = [True]
def var():
    n_[0] += 1
    return "v" + str(n_[0])
def of(s, t): return [v for v, x in s if x == t]
def gen(t, d, s): return {"I": I, "B": B, "C": C, "S": S, "Q": Q, "T": T, "M": M, "W": W, "O": O, "SS": SS}[t](d, s)
def common(t, d, s):
    """The forms that give a value of any type."""
    r = rnd.random()
    if r < .35: return f"(if {B(d-1,s)} then {gen(t,d-1,s)} else {gen(t,d-1,s)} endif)"
    v, vt = var(), pick("IBCSQTMO")
    ty = {"I": "Integer", "B": "Boolean", "C": "C", "S": "Set(Integer)", "Q": "Sequence(Integer)", "T": "Tuple(p : Integer, q : Boolean)", "M": "Map(Integer, Integer)", "O": "Set(C)"}[vt]
    return f"(let {v} : {ty} = {gen(vt,d-1,s)} in {gen(t,d-1,s+[(v,vt)])})"
def I(d, s):
    if d <= 0 or rnd.random() < .06:
        o = [str(rnd.randint(-2, 3)), "1"] + of(s, "I") * 2
        for v in of(s, "C"): o += [v + a for a in (".x", ".y", ".u", ".u")]
        for v in of(s, "T"): o += [v + ".p"] * 2
        for v in of(s, "P"): o += [v + ".k", v + ".j", v + ".j"]
        return pick(o)
    a = lambda: I(d - 1, s)
    k = rnd.randrange(28)
    if k == 24: return pick([f"{S(d-1,s)}->product({S(0,s)})->size()", f"{S(0,s)}->functions({S(0,s)})->size()", f"{SS(d-1,s)}->flatten()->size()"])
    if k == 25:
        v = var(); return f"{Q(d-1,s)}->sortedBy({v} | {I(d-1,s+[(v,'I')])})->{pick(['first','last','size'])}()"
    if k == 26: return pick([f"{BG(d-1,s)}->size()", f"{BG(d-1,s)}->count({a()})"])
    if k == 27:
        v = var(); return f"{S(d-1,s)}->collect({v} | {S(d-1,s+[(v,'I')])})->asSet()->size()"
    if k < 3: return f"({a()} {pick('+-*')} {a()})"
    if k < 5: return f"({a()} div {a()})"
    if k == 5: return f"({a()}).mod({a()})"
    if k < 8: return common("I", d, s)
    if k == 8: return f"{S(d-1,s)}->size()"
    if k == 9: return f"{pick([Q,Q,W,O])(d-1,s)}->size()"
    if k < 12: return f"{Q(d-1,s)}->{pick(['first','last'])}()"
    if k == 12: return f"{S(d-1,s)}->count({a()})"
    if k < 15:
        v = var(); return f"{pick([S,Q])(d-1,s)}->any({v} | {B(d-1,s+[(v,'I')])})"
    if k == 15: return f"{T(d-1,s)}.p"
    if k == 16: return f"{M(d-1,s)}.get({a()})"
    if k == 17: return f"Bag{{{a()}, {a()}}}->count({a()})"
    if k == 18: return f"(- ({a()}))"
    if k == 19: return f"{C(d-1,s)}.{pick('xyu')}"
    if QUERY[0] and k < 23: return f"{C(d-1,s)}.{pick(['qi','qj','qk'])}({a()})"
    return f"({a()} + 1)"
def B(d, s):
    if d <= 0 or rnd.random() < .04:
        o = ["true", "false"] + of(s, "B") * 2
        for v in of(s, "C"): o += [v + ".b", v + ".w", v + ".w"]
        for v in of(s, "T"): o += [v + ".q"]
        return pick(o)
    b, i = lambda: B(d - 1, s), lambda: I(d - 1, s)
    k = rnd.randrange(34)
    if k < 5: return f"({i()} {pick(['<','<=','>','>='])} {i()})"
    if k < 9:
        t = pick("IIBCSQTMO"); return f"({gen(t,d-1,s)} {pick(['=','<>'])} {gen(t,d-1,s)})"
    if k < 13: return f"({b()} {pick(['and','or','implies','xor'])} {b()})"
    if k < 15: return f"(not {b()})"
    if k < 19:
        t = pick('IBCSQTMO'); return f"({gen(t,d-1,s)}){'->' if t in 'SQO' else '.'}isUndefined()"
    if k < 21: return common("B", d, s)
    if k < 24:
        v = var(); r, t = pick([(S, "I"), (S, "I"), (W, "B"), (O, "C"), (O, "C"), (SS, "S")])
        return f"{r(d-1,s)}->{pick(['exists','forAll'])}({v} | {B(d-1,s+[(v,t)])})"
    if k < 26: return f"{S(d-1,s)}->{pick(['includes','excludes'])}({i()})"
    if k == 26: return f"{W(d-1,s)}->{pick(['includes','excludes'])}({b()})"
    if k == 27: return f"{O(d-1,s)}->{pick(['includes','excludes'])}({C(d-1,s)})"
    if k == 28: return f"{pick([S,Q,W,O])(d-1,s)}->{pick(['isEmpty','notEmpty'])}()"
    if k == 29: return f"{S(d-1,s)}->includesAll({S(d-1,s)})"
    if k == 30: return f"{T(d-1,s)}.q"
    if k == 31: return f"{C(d-1,s)}.{pick('bw')}"
    if QUERY[0]: return f"{C(d-1,s)}.{pick(['qb','qc'])}({pick(of(s,'I') + [I(d-1,s)])})"
    return f"(not {b()})"
def C(d, s):
    o = of(s, "C")
    if d <= 0 or rnd.random() < .5: return pick(o + [v + ".o" for v in o] * 2) if o else "C.allInstances()->any(z | z.main)"
    if rnd.random() < .5: return common("C", d, s)
    v = var(); return f"{O(d-1,s)}->any({v} | {v}.main and {B(d-1,s+[(v,'C')])})"
def S(d, s):
    a = lambda: I(d - 1, s)
    k = rnd.randrange(16)
    if d <= 0 or k < 4: return pick([f"Set{{{I(min(d-1,1),s)}, {I(0,s)}}}", f"Set{{{I(0,s)}}}"] + of(s, "S") + [v + ".s" for v in of(s, "C")] * 2)
    if k < 6: return f"{S(d-1,s)}->including({a()})"
    if k < 8: return f"{S(d-1,s)}->{pick(['union','intersection'])}({S(d-1,s)})"
    if k == 8: return f"({S(d-1,s)} - {S(d-1,s)})"
    if k < 11:
        v = var(); return f"{S(d-1,s)}->{pick(['select','reject'])}({v} | {B(d-1,s+[(v,'I')])})"
    if k == 11: return common("S", d, s)
    if k == 12: return f"{M(d-1,s)}.keys()"
    if k == 13: return f"Set{{({I(0,s)})..({I(0,s)})}}"
    r, t = pick([(S, "I"), (O, "C")]); v = var()
    return f"{r(d-1,s)}->collect({v} | {I(d-1,s+[(v,t)])})->asSet()"
def W(d, s):
    if d > 0 and rnd.random() < .3: return f"{W(d-1,s)}->union({W(d-1,s)})"
    return f"Set{{{B(min(d-1,1),s)}, {B(0,s)}}}"
def O(d, s):
    k = rnd.randrange(6)
    if d <= 0 or k < 2: return pick(["C.allInstances()"] + of(s, "O"))
    if k < 4: return f"Set{{{C(d-1,s)}, {C(0,s)}}}"
    v = var(); return f"{O(d-1,s)}->{pick(['select','reject'])}({v} | {B(d-1,s+[(v,'C')])})"
def SS(d, s):
    return pick([f"Set{{{S(d-1,s)}, {S(0,s)}}}", f"Set{{{I(0,s)}, 1}}->powerset()"])
def Q(d, s):
    k = rnd.randrange(9)
    if d <= 0 or k < 3: return pick([f"Sequence{{{I(min(d-1,1),s)}, {I(0,s)}}}", f"Sequence{{{I(0,s)}}}"] + of(s, "Q"))
    if k == 3: return f"{Q(d-1,s)}->append({I(d-1,s)})"
    if k == 4: return f"{Q(d-1,s)}->union({Q(d-1,s)})"
    if k == 5: return f"{Q(d-1,s)}->subSequence({I(0,s)}, {I(0,s)})"
    if k == 6: return common("Q", d, s)
    v = var(); return f"{Q(d-1,s)}->{pick(['select','reject'])}({v} | {B(d-1,s+[(v,'I')])})"
def BG(d, s):
    if d > 0 and rnd.random() < .5: return f"{BG(d-1,s)}->union({pick([BG,S])(d-1,s)})"
    return f"Bag{{{I(d-1,s)}, {I(0,s)}}}"
def T(d, s):
    if d > 0 and rnd.random() < .25: return common("T", d, s)
    return pick([f"Tuple{{p = {I(d-1,s)}, q = {B(d-1,s)}}}"] + of(s, "T"))
def M(d, s):
    if d > 0 and rnd.random() < .5: return pick([common("M", d, s), f"{M(d-1,s)}.put({I(d-1,s)}, {I(d-1,s)})"])
    return pick([f"Map{{{I(0,s)} |-> {I(d-1,s)}}}", f"Map{{1 |-> {I(0,s)}, 2 |-> {I(0,s)}}}"] + of(s, "M"))
def F(d, s):
    """A formula with oclIsEnabled()."""
    k = rnd.randrange(10)
    ps = of(s, "P")
    if d <= 0 or k < 2: return pick([pick(ps) + ".oclIsEnabled()"] * 2 + [B(min(d, 2), s)] * 2 + [f"({pick(ps)}.j > 0)"])
    if k < 4: return f"(not {F(d-1,s)})"
    if k < 9: return f"({F(d-1,s)} {pick(['and','or','implies'])} {F(d-1,s)})"
    v = var(); return f"P.allInstances()->{pick(['exists','forAll'])}({v} | {F(d-1,s+[(v,'P')])})"
def body(n, s, d):
    out = []
    for _ in range(n):
        r = rnd.random()
        if r < .2: out.append(f"l1 := {I(d,s)}")
        elif r < .3: out.append(f"lb := {B(d,s)}")
        elif r < .6: out.append(f"{pick(['self','self','d'])}.{pick('xyu')} := {I(d,s)}")
        elif r < .7: out.append(f"self.{pick('bw')} := {B(d,s)}")
        elif r < .8: out.append(f"self.s := {S(d,s)}")
        elif r < .9: out.append(f"{pick(['self','d'])}.o := {C(d,s)}")
        else: out.append(f"if {B(d,s)} then {body(1,s,d-1)} else {body(1,s,d-1)} end")
    return ";\n    ".join(out)
sc = [("self", "C"), ("d", "C"), ("l1", "I"), ("lb", "B")]
QUERY[0] = False
qs = [("self", "C"), ("a", "I")]
# A query call that USE refuses stays on USE's call stack, and oclIsEnabled() is then N/A in every later check, so a model
# has preconditions on its queries or invariants with oclIsEnabled(), not both.
PRE = rnd.random() < .5
pre = lambda name: pick(["", "" if not PRE else f"\n    pre {name}: {pick(['a > 0','self.x < 2','a = self.u','not self.w','self.main'])}"])
queries = "".join(f"  {n}(a : Integer) : {t} = {g(2,qs)}{pre('p' + n)}\n\n" for n, t, g in
                  [("qi", "Integer", I), ("qj", "Integer", I), ("qk", "Integer", I), ("qb", "Boolean", B), ("qc", "Boolean", B)])
act = body(BD, sc, 2)
setup = body(BD, sc, 2)
apre = pick(["", "", "\n    pre more: " + B(2, [("self", "C")])])
QUERY[0] = True
invs = []
for k in range(NI):
    if not PRE and rnd.random() < .3: invs.append(f"context {pick(['p','p, r'])} : P inv I{k}: {F(3,[('p','P')])}"); continue
    vs = pick([["a"], ["a", "b"], []]); s = [(v, "C") for v in (vs or ["self"])]
    invs.append(f"context {', '.join(vs) + ' : ' if vs else ''}C inv I{k}: {B(D,s)}")
model = f'''@tla(init="C::setup", invariants="every-state")
model M

@tla(objects="3")
class C
attributes
  x : Integer
  y : Integer init: 1
  u : Integer
  b : Boolean init: false
  w : Boolean
  o : C
  s : Set(Integer)
  main : Boolean init: false
  n : Integer init: 0
operations
{queries}  setup()
  begin
    declare d : C, l1 : Integer, lb : Boolean, p : P;
    p := new P; p.k := 1; p := new P;
    d := new C;
    d.x := {rnd.randint(-1,3)};
    self.main := true;
    self.x := {rnd.randint(0,2)};
    {setup}
  end

  @tla(step="call")
  act()
  begin
    declare d : C, l1 : Integer, lb : Boolean;
    d := self;
    self.n := 1;
    {act}
  end
    pre once: self.main and self.n = 0{apre}
end

@tla(objects="2")
class P
attributes
  k : Integer init: 0
  j : Integer
operations
  process run()
  begin
    label A: await self.k = 1;
    self.k := 2
  end
end

constraints
''' + "\n".join(invs) + "\n"
W_ = f"{WORK}/{seed}"; shutil.rmtree(W_, ignore_errors=True); os.makedirs(W_)
def write(f, t): open(f"{W_}/{f}", "w").write(t)
def read(f): return open(f"{W_}/{f}").read()
write("m.use", model)
A = ["x", "y", "u", "b", "w"]
q = "\n".join(f"?C.allInstances()->select(z|z.main = {w})->collect(z|z.{a})" for a in A for w in ("true", "false"))
write("u.cmd", f"!new C('c0')\n!c0.setup()\n{q}\ncheck\n!c0.act()\n{q}\ncheck\n")
write("t.cmd", f"tla {W_}/out\n")
def use(f):
    r = subprocess.run(["java", "-Xss512m", "-XX:TieredStopAtLevel=1", "-jar", HOME + "/lib/use-gui.jar", "-H=" + HOME, "-nogui", "-nr", W_ + "/m.use", W_ + "/" + f],
                       capture_output=True, text=True, stdin=subprocess.DEVNULL, timeout=200)
    return re.sub(r"Picked up.*\n", "", r.stdout + r.stderr)
uo = use("u.cmd"); write("u.txt", uo)
to = use("t.cmd"); write("t.txt", to)
if not os.path.exists(W_ + "/out/M.tla"):
    print(seed, "NO SPEC", (uo + to)[-400:]); sys.exit(2)
have = [k for k in range(NI) if re.search(rf"^I{k} ==", read("out/M.tla"), re.M)]
cfg = re.split(r"\n(?=(?:SPECIFICATION|INIT|INVARIANT))", read("out/M.cfg"))[0]
MM = "(CHOOSE z \\in C : C_main[z] = TRUE)"
def tlc(ks):
    p = "---- MODULE Probe ----\nEXTENDS M\n"
    p += f'PV == LET mm == {MM} dd == CHOOSE z \\in C : C_main[z] # TRUE IN PrintT(<<"ST", C_n[mm], ' + ", ".join(f"C_{a}[{z}]" for a in A for z in ("mm", "dd")) + ">>)\n"
    p += "".join(f'P{k} == PrintT(<<"GO", C_n[{MM}], {k}>>) /\\ PrintT(<<"INV", C_n[{MM}], {k}, I{k}>>)\n' for k in ks) + "====\n"
    write("out/Probe.tla", p)
    write("out/Probe.cfg", cfg + "\nINIT Init\nNEXT C_act\nCHECK_DEADLOCK FALSE\nINVARIANT PV\n" + "".join(f"INVARIANT P{k}\n" for k in ks))
    x = subprocess.run(["java", "-Xss64m", "-XX:TieredStopAtLevel=1", "-XX:+UseParallelGC", "-cp", JAR, "tlc2.TLC", "-workers", "1", "-metadir", W_ + "/md", "Probe.tla"],
                       cwd=W_ + "/out", capture_output=True, text=True, timeout=300).stdout
    write("tlc.txt", x); return x
T_, ST, loud, live, steperr = {}, {}, {}, list(have), 0
while True:
    x = tlc(live)
    for a, k, v in re.findall(r'<<"INV", (\d+), (\d+), (\w+)>>', x): T_[int(a), int(k)] = v == "TRUE"
    for a, v in re.findall(r'<<"ST", (\d+), (.*)>>', x): ST[int(a)] = [z.strip() for z in v.split(",")]
    if "No error has been found" in x: break
    go = re.findall(r'<<"GO", (\d+), (\d+)>>', x)
    if go and (int(go[-1][0]), int(go[-1][1])) not in T_:
        st, k = map(int, go[-1]); why = re.findall(r"Error: (.*(?:\n(?!Error).*){0,4})", x)
        loud[st, k] = " ".join(why)[:300].replace("\n", " "); live.remove(k); continue
    steperr = 1; break
bad, n, notok, lk = 0, 0, 0, [0, 0]
for st, part in enumerate(re.split(r"checking invariants\.\.\.", uo)[1:]):
    if steperr and st > 0: break
    for k, v in re.findall(r"\w::I(\d+)[^:]*: (OK|FAILED|N/A)", part):
        key = (st, int(k))
        if key in loud:
            lk[v == "OK"] += 1
            if v == "OK": print(seed, "LOUD-OK", key, loud[key][:200], invs[int(k)][:300])
            continue
        if key not in T_: continue
        n += 1; notok += v != "OK"
        if T_[key] != (v == "OK"):
            bad += 1; print(seed, "SILENT" if T_[key] else "ALARM", key, v, invs[int(k)][:500])
vals = re.findall(r"-> (Bag\{.*?\}) : ", uo)
for st in range(len(vals) // (2 * len(A))):
    us = [re.sub(r"^\w+\{(.*)\}$", r"\1", z) for z in vals[st * 2 * len(A):(st + 1) * 2 * len(A)]]
    us = [{"true": "TRUE", "false": "FALSE", "Undefined": "Undef", "null": "Undef"}.get(z, z) for z in us]
    ran = st == 0 or st in ST
    if steperr and st not in ST: continue
    # A call that USE refuses leaves the state, and the spec has no successor.
    want = us if ran else ST.get(0)
    if (ST.get(st) if ran else us) != want: bad += 1; print(seed, "STATE", st, us, ST.get(st))
print(seed, "compared", n, "notok", notok, "specs", len(have), "of", NI, "states", sorted(ST), "loud", lk[0], "loud-ok", lk[1], "steperr", steperr, "bad", bad)
sys.exit(1 if bad else 0)
