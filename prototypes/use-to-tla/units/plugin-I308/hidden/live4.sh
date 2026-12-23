#!/bin/bash
# Public journey: .claude/skills/verify-tla-plugin/journeys/runtime-type-refused
# live4.sh USE_HOME TLC_JAR SCRATCH   (absolute paths)
# Compares the verdict of `tla -check` with USE's own check, with at least two models per finding.
# Prints one line per case, then "PASS live", or "FAIL <case>" for each case that differs. Exit 0 only on PASS.
# ONLY=<text> runs the cases whose name contains the text.
exec python3 -I - "$@" <<'PY'
import json, os, re, shutil, subprocess, sys
from concurrent.futures import ThreadPoolExecutor
home, jar, work = sys.argv[1:4]
BUMP = '''  @tla(step="call")
  bump() begin self.x := self.x + 1 end
    pre p: self.x < 2
'''
def model(inv, attrs="", setup="self.x := 0", ops=BUMP, head="", rest="", n=1, decl=""):
    return f'''@tla(init="C::setup", invariants="every-state")
model M
{head}
@tla(objects="{n}")
class C
attributes
  x : Integer init: 0
  b : Boolean init: true
  u : Boolean
{attrs}operations
  setup() begin {decl}{setup} end
{ops}end
{rest}
constraints
{inv}
'''
I = "context C inv I: "
C = "!new C('c')\n!c.setup()\ncheck\n"
B = C + "!c.bump()\ncheck\n"
def go(inv, body, par="p : Boolean", dom='param_p="true"', attrs=""):
    return model(I + inv, attrs=attrs, ops=f'  @tla(calls="1", {dom})\n  go({par}) begin {body} end\n')
def link(inv, setup, decl="", n=1): return model(I + inv, attrs="  o : C\n", setup=setup, decl=decl, n=n, rest="association B between C[*] role f; C[*] role g end")
TT = "  t : Tuple(p : Integer, q : Integer)\n  k : Tuple(p : Integer, q : Integer)\n  n : Integer\n"
def named(k): return "3-inv-" + k, model(f"context C inv {k}: self.x < 1"), B, f"NAME_RESERVED C::{k}: C::{k} has the reserved name {k} is not supported."
def constant(k, v=1): return f"3-const-{k}", model(I + f"self.x < {k}", head=f"constants {k} : Integer"), B, None, f"constants {k} = {v}\n"
OUT = "removed=C::I(UNKNOWN_OPERATION)"
def eq(k, s): return f"(if self.b then {k}{{self}}->select(z|z.x > 5) else {k}{{1}} endif) = {s}"
# name, model, USE commands, the plugin's required text when it is not a plain agreement, commands before the model's own
CASES = [
    # 1. a parameter that the body assigns
    ("1-if", go("self.x = 0 or self.x = 2", "p := self.u; label L2: self.x := if p then 1 else 2 endif"), C + "!c.go(true)\ncheck\n"),
    ("1-if-ok", go("self.x <> 2", "p := self.u; label L2: self.x := if p then 1 else 2 endif"), C + "!c.go(true)\ncheck\n"),
    ("1-not", go("self.x = 0 or self.x = 2", "p := self.u; label L2: self.x := if not p then 1 else 2 endif"), C + "!c.go(true)\ncheck\n"),
    ("1-defined", go("self.x < 2", "p := self.b; label L2: self.x := if p then 1 else 2 endif"), C + "!c.go(true)\ncheck\n"),
    ("1-unassigned", go("self.x < 1", "self.x := 0; label L2: self.x := if p then 1 else 2 endif"), C + "!c.go(true)\ncheck\n"),
    # 2. an equality that the static types do not decide
    ("2-if", model(I + eq("Set", "Set{1}->select(z|z > 5)")), C, OUT),
    ("2-let", model(I + "let q : Set(OclAny) = Set{self}->select(z|z.x > 5) in q = Set{1}->select(z|z > 5)"), C, OUT),
    ("2-sequence", model(I + eq("Sequence", "Sequence{1}->select(z|z > 5)")), C, OUT),
    ("2-nested", model(I + "(if self.b then Set{Set{self}->select(z|z.x > 5)} else Set{Set{1}} endif) = Set{Set{1}->select(z|z > 5)}"), C, OUT),
    ("2-tuple", model(I + "(if self.b then Tuple{p = Set{self}->select(z|z.x > 5)} else Tuple{p = Set{1}} endif) = Tuple{p = Set{1}->select(z|z > 5)}"), C, OUT),
    ("2-undefined", model(I + "(if self.b then Set{self.u} else Set{1} endif) = Set{self.o}", attrs="  o : C\n"), C, OUT),
    ("2-attribute", model(I + "self.t = self.k", attrs=TT, setup="self.t := Tuple{p = null, q = self.n}; self.k := Tuple{p = self.n, q = null}"), C, OUT),
    ("2-as-set", model(I + "let q : Sequence(OclAny) = Sequence{self}->select(z|z.x > 5) in q->asSet() = Set{1}->select(z|z > 5)"), C, OUT),
    ("2-product", model(I + "let q : Set(OclAny) = Set{self}->select(z|z.x > 5) in q->product(Set{1}) = Set{1}->select(z|z > 5)->product(Set{1})"), C, OUT),
    ("2-assigned-later", model(I + "self.t = self.k", attrs=TT, setup="self.t := Tuple{p = 1, q = 1}; self.k := Tuple{p = 1, q = 1}",
        ops='  @tla(step="call")\n  bump() begin self.x := self.x + 1; self.t := Tuple{p = null, q = self.n}; self.k := Tuple{p = self.n, q = null} end\n    pre p: self.x < 2\n'), B, OUT),
    ("2-other-operation", model(I + "self.x <> 2", attrs=TT, setup="self.t := Tuple{p = 1, q = 1}; self.k := Tuple{p = 1, q = 1}",
        ops='  @tla(step="call")\n  aim() begin self.x := if self.t = self.k then 1 else 2 endif end\n  @tla(step="call")\n  bump() begin self.t := Tuple{p = null, q = self.n}; self.k := Tuple{p = self.n, q = null} end\n'),
        C + "!c.bump()\n!c.aim()\ncheck\n", "removed=C::aim(UNKNOWN_OPERATION)"),
    ("2-same", model(I + "(if self.b then Set{1, 2} else Set{3} endif) = Set{2, 1}"), C),
    ("2-empty", model(I + "Set{1}->select(z|z > 5) = Set{self.x}->reject(z|z < 5)"), C),
    ("2-different", model(I + "(if self.b then Set{self}->select(z|z.x > 5) else Set{1} endif) <> Set{1}->select(z|z > 5)"), C),
    # 3. a reserved word of the configuration file or of TLA+
    *map(named, ["CONSTRAINT", "INVARIANT", "PROPERTY", "POSTCONDITIONS", "_POSSIBLE", "SPECIFICATION", "INIT", "LAMBDA", "NEW", "WITNESS"]),
    ("3-model-THEOREM", model(I + "self.x < 1").replace("model M", "model THEOREM"), B, "NAME_RESERVED model THEOREM: model THEOREM has the reserved name THEOREM is not supported."),
    ("3-model-LAMBDA", model(I + "self.x < 1").replace("model M", "model LAMBDA"), B),
    *map(constant, ["INIT", "CONSTRAINT", "SYMMETRY"]),
    ("3-attribute", model(I + "self.CONSTRAINT < 4", attrs="  CONSTRAINT : Integer init: 3\n  LAMBDA : Integer init: 3\n  IF : Integer init: 3\n"), B),
    ("3-class", model(I + "self.x < 1").replace("class C", "class VIEW").replace("C::", "VIEW::").replace("context C", "context VIEW"), B.replace("new C", "new VIEW")),
    # 4. an init operation that USE refuses
    ("4-twice", link("self.x <> 0", "self.x := 1; insert (self, self) into B; insert (self, self) into B"), C, "EVALUATION_ERROR C::setup: insert of a link that exists into B"),
    ("4-twice-local", link("self.x <> 0", "self.x := 1; d := self; insert (self, self) into B; insert (d, self) into B", "declare d : C; "), C, "EVALUATION_ERROR C::setup: insert of a link that exists into B"),
    ("4-undefined", link("self.x <> 0", "self.x := 1; insert (self.o, self) into B"), C, "EVALUATION_ERROR C::setup: insert of an undefined object into B"),
    ("4-assign", link("self.x <> 0", "self.x := 1; self.o.x := 2"), C, "EVALUATION_ERROR C::setup: assignment to x of an undefined object"),
    ("4-two-links", link("self.x < 1", "d := new C; insert (self, d) into B; insert (d, self) into B", "declare d : C; ", 2), B),
]
def use(d, f):
    r = subprocess.run(["java", "-XX:TieredStopAtLevel=1", "-jar", home + "/lib/use-gui.jar", "-H=" + home, "-nogui", "-nr", d + "/m.use", d + "/" + f],
                       stdin=subprocess.DEVNULL, stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True, timeout=300)
    return r.stdout
def one(case):
    name, text, cmds, required, pre = case + (None, "")[len(case) - 3:]
    d = f"{work}/{name}"; shutil.rmtree(d, ignore_errors=True); os.makedirs(d)
    open(d + "/m.use", "w").write(text)
    open(d + "/u.cmd", "w").write(pre + cmds)
    open(d + "/t.cmd", "w").write(pre + f"tla -check -tlc {jar} {d}/out\n")
    u, t = use(d, "u.cmd"), use(d, "t.cmd")
    marks = re.findall(r"^checking invariant .*?: ?(OK|FAILED|N/A)", u, re.M)
    judged = "no verdict" if len(marks) != cmds.count("check\n") else "OK" if set(marks) == {"OK"} else "NOT OK"
    try: verdict = json.load(open(d + "/out/tla-verdict.json"))
    except (OSError, ValueError): verdict = {}
    outcome = verdict.get("outcome")
    said = re.search(r"^(?:Error|Warning): (tla: .*)", t, re.M)
    says = outcome if outcome == "pass" or not said else said.group(1)
    # Plain agreement: a pass when USE says OK, a violation when it does not. Any other stop needs the required text.
    ok = judged != "no verdict" and (outcome == ("pass" if judged == "OK" else "invariant_violated") if required is None else outcome != "pass" and required in t)
    return ok, name, f"{'ok  ' if ok else 'FAIL'} {name}: USE {judged}; plugin {str(says)[:190]}"
bad = []
only = os.environ.get("ONLY", "")
cases = [c for c in CASES if only in c[0]]
with ThreadPoolExecutor(2) as pool:
    for ok, name, line in pool.map(one, cases):
        print(line, flush=True)
        if not ok: bad.append(name)
for name in bad: print("FAIL " + name)
print("PASS live" if not bad else f"{len(bad)} of {len(cases)} cases differ")
sys.exit(bool(bad))
PY
