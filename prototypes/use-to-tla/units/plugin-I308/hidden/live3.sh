#!/bin/bash
# Public journey: .claude/skills/verify-tla-plugin/journeys/unread-query-refused
# live3.sh USE_HOME TLC_JAR SCRATCH   (absolute paths)
# Compares the verdict of `tla -check` with USE's own check, with at least two models per cause of silent or loud errors.
# Prints one line per case, then "PASS live", or "FAIL <case>" for each case that differs. Exit 0 only on PASS.
# ONLY=<text> runs the cases whose name contains the text.
exec python3 -I - "$@" <<'PY'
import json, os, re, shutil, subprocess, sys
home, jar, work = sys.argv[1:4]
F = "  f(n : Integer) : Integer = n\n    pre small: n < 3\n"
def step(body): return f'''
  @tla(step="call")
  bump()
  begin
    {body}
  end
    pre two: self.x < 2
'''
def model(inv, ops=F, setup="declare d : C; d := new C", body="self.x := self.x + 1", attrs="", rest="", head="", run=None):
    return f'''@tla(init="C::setup", invariants="every-state")
model M
{head}
@tla(objects="2")
class C
attributes
  x : Integer init: 0
  u : Integer
  b : Boolean
  t : String init: 'a'
  s : Set(Integer)
{attrs}operations
  setup()
  begin
    {setup}
  end
{ops}{step(body) if run is None else run}end
{rest}
constraints
{inv}
'''
def proc(body, ops="", inv="self.y < 9", decl="", extra=""):
    return f'''@tla(init="C::setup", invariants="every-state")
model M

@tla(objects="1")
class C
operations
  setup()
  begin
    declare q : P; q := new P
  end
end

@tla(objects="1")
class P
attributes
  y : Integer init: 0
  z : Integer init: 0
operations
  process run()
  begin
    {decl}{body}
  end
{ops}end
{extra}
constraints
context P inv Lt: {inv}
'''
def calls(body, inv, decl=""):
    return model(I + inv, ops="", run=f'''
  @tla(calls="1")
  bump()
  begin
    {decl}{body}
  end
''')
C = "!new C('p')\n!p.setup()\ncheck\n"
B = C + "!p.bump()\ncheck\n"
def P(steps): return "!new P('q')\ncheck\n" + "step q\ncheck\n" * steps
I = "context C inv Lt: "
Z = "EVALUATION_ERROR C::f: precondition small failed"
# name, model, commands before the model's own (constants), USE commands, the plugin's required text when it is not a plain agreement
CASES = [
    # 1. a value that TLC never evaluates
    ("1-unread", model(I + "self.x < 1", body="declare v : Integer; v := self.f(7); self.x := self.x + 1"), "", B, Z),
    ("1-unread-pass", model(I + "self.x < 5", body="declare v : Integer; v := self.f(7); self.x := self.x + 1"), "", B, Z),
    ("1-overwritten", model(I + "self.x < 5", body="declare v : Integer; v := self.f(7); v := 1; self.x := self.x + v"), "", B, Z),
    ("1-init", model(I + "self.x < 5", setup="declare v : Integer; v := self.f(7); self.x := 1"), "", C, Z),
    ("1-unread-defined", model(I + "self.x < 5", body="declare v : Integer; v := self.f(2); self.x := self.x + 1"), "", B + "!p.bump()\ncheck\n", None),
    ("1-map-pair", model(I + "Map{self.u |-> self.f(7)}.isUndefined()"), "", C, Z),
    ("1-map-order", model(I + "Map{1 |-> self.u, self.f(7) |-> 1}.isUndefined()"), "", C, None),
    ("1-sorted", model(I + "Sequence{7}->sortedBy(e | self.f(e))->size() = 1"), "", C, Z),
    ("1-formula", proc("label A: self.y := 1", "  g(n : Integer) : Boolean = n > 0\n    pre small: n < 3\n")
        .replace("  z : Integer init: 0", "  z : Integer init: 0\n  u : Integer").replace("inv Lt: self.y < 9", "inv Lt: ((self.oclIsEnabled() and self.u > 0) and self.g(7)) or true"), "", "!new P('q')\ncheck\n", "EVALUATION_ERROR P::g: precondition small failed"),
    ("1-nested", model(I + "self.f(" * 9 + "self.x" + ")" * 9 + " < 9"), "", B, None),
    # 2. names
    ("2-label-done", proc("label A: self.z := 1; label Done: await self.z = 5; self.y := 1"), "", P(3), "tla: DEADLOCK after 1 steps"),
    ("2-label-done-ends", proc("label A: self.z := 1; label Done: self.y := self.y + 1", inv="self.y < 2"), "", P(3), None),
    ("2-label-await", calls("label await_1: self.x := self.x + 1; await self.x = 5; self.x := self.x + 1", "self.x < 2"), "", C + "!p.bump()\n? p.x\n", "tla: DEADLOCK after 2 steps"),
    ("2-label-idle", calls("self.x := self.x + 1; label Idle: self.x := self.x + 1", "self.x < 3"), "", B, None),
    ("2-label-next-pc", proc("label next: self.z := 1; label pc: self.y := 1"), "", P(2), None),
    ("2-label-local", proc("label A: v := 1; label v: self.y := v", decl="declare v : Integer; "), "", P(2), None),
    ("2-label-twice", proc("label A: self.go(); label L: self.y := self.y + 1", "  go()\n  begin\n    label L: self.y := self.y + 3\n  end\n", "self.y < 4"), "", P(3), None),
    ("2-label-twice-pass", proc("label A: self.go(); label L: self.y := self.y + 1", "  go()\n  begin\n    label L: self.y := self.y + 3\n  end\n", "self.y < 5"), "", P(3), None),
    ("2-argument", proc("label A: self.go((self.y + 1) * 2); label B: self.y := 1", "  go(a : Integer)\n  begin\n    label G: self.y := a\n  end\n    pre two: a = 2\n", "self.y < 2"), "", P(3), None),
    ("2-shadow-let", model(I + "let v : Integer = 1 in (let v : Integer = v + 1 in v = 2)"), "", B, None),
    ("2-shadow-quantifier", model(I + "Set{1, 2}->exists(e | Set{3}->forAll(e | e = 3) and e = 2)"), "", B, None),
    ("2-shadow-with", proc("label A: with v in Set{1, 2} do with v in Set{v} do self.y := v end end"), "", "!new P('q')\ncheck\nstep q 1 1\ncheck\n", None),
    ("2-implicit", model(I + "C.allInstances()->select(x >= 0)->size() = 2 and C.allInstances().x->asSet()->includes(self.x)"), "", C, None),
    ("2-constant-a", model(I + "self.x < a and (self.b or true)", head="constants a : Integer\n"), "constants a = 3\n", B, None),
    ("2-tuple-field", model(I + "Tuple{IF = 1, _ = 2}.IF = 1"), "", C, None),
    ("2-attribute-frame", proc("label A: v := 1; label B: self.y := v", decl="declare v : Integer; ").replace("  z : Integer init: 0", "  z : Integer init: 0\n  run_v : Integer init: 5\n  run_pc : Integer init: 6").replace("< 9", "< 2 and self.run_v = 5 and self.run_pc = 6"), "", P(2), None),
    # 3. values
    ("3-newline", model(I + "self.t = 'a\\nb'", body="self.t := 'a\\nb'; self.x := 1"), "", B, None),
    ("3-newline-size", model(I + "'a\\nb\\r\\t'.size() = 5"), "", C, None),
    ("3-constant-string", model(I + "self.t.size() < N.size()", head="constants N : String\n"), "constants N = 'a\\\\b\"'\n", C, None),
    ("3-constant-negative", model(I + "self.x < N", head="constants N : Integer\n"), "constants N = -3\n", C, None),
    ("3-constant-set", model(I + "N->includes(self.x - 1)", head="constants N : Set(Integer)\n"), "constants N = Set{-1, 0, 1}\n", B, None),
    # 4. equality across kinds of collection
    ("4-bag-sequence", model(I + "Bag{1} = Sequence{1}"), "", C, None),
    ("4-empty", model(I + "Bag{1} <> Sequence{1} and Map{1 |-> 1} <> Bag{1}"), "", C, None),
    ("4-map-sequence", model(I + "Map{1 |-> 1} = Sequence{1}"), "", C, None),
    ("4-undefined", model(I + "oclUndefined(Bag(Integer)) = oclUndefined(Sequence(Integer))"), "", C, None),
    ("4-mixed", model(I + "Set{Bag{1}, Sequence{1}}->size() = 1"), "", C, "C::Lt(UNKNOWN_EXPRESSION)"),
    ("4-element", model(I + "Set{'a'}->select(e | false) = Set{1}->select(e | false)"), "", C, "C::Lt(UNKNOWN_OPERATION)"),
    ("4-same", model(I + "Bag{1, 1, 2} = Bag{2, 1, 1} and Sequence{1} <> Sequence{1, 1} and Set{Set{1}} = Set{Set{1}}"), "", C, None),
]
CASES = [c for c in CASES if os.environ.get("ONLY", "") in c[0]]
def use(d, f):
    r = subprocess.run(["java", "-XX:TieredStopAtLevel=1", "-jar", home + "/lib/use-gui.jar", "-H=" + home, "-nogui", "-nr", d + "/m.use", d + "/" + f], capture_output=True, text=True, stdin=subprocess.DEVNULL, timeout=200)
    return r.stdout + "\n" + r.stderr
bad = 0
for name, text, pre, cmds, required in CASES:
    d = f"{work}/{name}"; shutil.rmtree(d, ignore_errors=True); os.makedirs(d)
    open(d + "/m.use", "w").write(text); open(d + "/u.cmd", "w").write(pre + cmds); open(d + "/t.cmd", "w").write(pre + f"tla -check -tlc {jar} {d}/out\n")
    u, t = use(d, "u.cmd"), use(d, "t.cmd")
    if "The step needs a choice" in u: sys.exit(f"SETUP: {name}: USE did not run the step")
    open(d + "/u.txt", "w").write(u); open(d + "/t.txt", "w").write(t)
    marks = re.findall(r"^checking invariant .*?: ?(OK|FAILED|N/A)|^(N/A)", u, re.M)
    judged = "no verdict" if not marks else "OK" if all(a == "OK" for a, _ in marks) else "NOT OK"
    try: verdict = json.load(open(d + "/out/tla-verdict.json"))
    except (OSError, ValueError): verdict = {}
    passed = verdict.get("outcome") == "pass"
    error = re.search(r"^(?:Error|Warning): (tla: .*)", t, re.M)
    says = "pass" if passed else (error.group(1) if error else "no verdict")
    ok = judged != "no verdict" and (passed == (judged == "OK") if required is None else not passed and required in t)
    # A run that TLC cannot finish is no agreement, whatever USE says.
    ok = ok and "TLC_OUTPUT_UNKNOWN" not in t and bool(passed or error)
    print(f"{'ok  ' if ok else 'FAIL'} {name}: USE {judged}; plugin {says[:190]}", flush=True)
    bad += not ok
    if not ok: print("FAIL " + name)
print("PASS live" if not bad else f"{bad} of {len(CASES)} cases differ")
sys.exit(bool(bad))
PY
