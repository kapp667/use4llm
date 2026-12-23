#!/bin/bash
# Public journey: .claude/skills/verify-tla-plugin/journeys/undefined-violated
# live.sh USE_HOME TLC_JAR SCRATCH   (absolute paths)
# Compares the verdict of `tla -check` with USE's own check on one model or more per issue.
# Prints one line per case, then "PASS live", or "FAIL <case>" for each case that differs. Exit 0 only on PASS.
exec python3 - "$@" <<'PY'
import json, os, re, shutil, subprocess, sys
home, jar, work = sys.argv[1:4]
STEP = '''
  @tla(step="call")
  bump()
  begin
    self.x := self.x + 1
  end
    pre small: self.x < 2
'''
def model(inv, ops="", attrs="", setup="declare d : C; d := new C", spre="", step=STEP, rest=""):
    return f'''@tla(init="C::setup", invariants="every-state")
model M

@tla(objects="2")
class C
attributes
  x : Integer init: 0
  b : Boolean
  u : Integer
  o : C
  s : Set(Integer)
{attrs}operations
  setup()
  begin
    {setup}
  end
{spre}{step}{ops}end
{rest}
constraints
{inv}
'''
def proc(body, ops, inv):
    return model("context P inv Lt: " + inv, step="", setup="declare q : P; q := new P", rest=f'''
@tla(objects="1")
class P
attributes
  y : Integer init: 0
  u : Integer
operations
  process run()
  begin
    {body}
  end
{ops}end
''')
C = "!new C('p')\n!p.setup()\ncheck\n"
B = C + "!p.bump()\ncheck\n"
P = "!new P('q')\ncheck\n" + "step q\ncheck\n" * 4
TWO = "label A: self.u := self.u; label B: self.u := self.u"
I = "context C inv Lt: "
# name, model, USE commands, the plugin's required result when it is not a plain agreement with USE's check
CASES = [
    ("308-iterator", model(I + "Set{self.b}->forAll(e | not (if e then 1 else 2 endif).isUndefined())"), B, None),
    ("308-receiver", model(I + "self.o.uno() = 1", ops="  uno() : Integer = 1\n"), B, None),
    ("309-init", model(I + "self.x < 9", spre="    pre never: self.x = 9\n"), "!new C('p')\n!p.setup()\n", "C::setup: assertion 'precondition never' failed"),
    ("309-query", model(I + "self.f() < 5", ops="  f() : Integer = 0\n    pre never: self.x > 5\n"), B, "C::f: precondition never failed"),
    ("309-query-let", model(I + "let v : Integer = self.f() in 1 = 1", ops="  f() : Integer = 0\n    pre never: self.x > 5\n"), B, "C::f: precondition never failed"),
    ("309-query-including", model(I + "self.s->including(self.f())->isUndefined()", ops="  f() : Integer = 0\n    pre never: self.x > 5\n"), B, "C::f: precondition never failed"),
    ("309-query-undefined", model(I + "self.f() < 5", ops="  f() : Integer = 0\n    pre never: self.u > 5\n"), B, "C::f: precondition never failed"),
    ("309-query-true", model(I + "self.f(self.x) < 5", ops="  f(a : Integer) : Integer = a\n    pre same: a = self.x\n"), B, None),
    ("309-procedure", proc("label A: self.go(9); label B: self.y := 1", "  go(a : Integer)\n  begin\n    label G: self.y := 5\n  end\n    pre never: self.y = a\n", "self.y < 5"), P, "tla: DEADLOCK after 0 steps"),
    ("309-procedure-true", proc("label A: self.go(0); label B: self.y := 1", "  go(a : Integer)\n  begin\n    label G: self.y := 5\n  end\n    pre same: self.y = a\n", "self.y < 5"), P, None),
    ("310-reuse", model(I + "self.x < 5", step='''
  @tla(calls="1 reuse")
  bump()
  begin
    declare v : Integer;
    if v.isUndefined() then v := 1 else self.x := 5 end; label L: self.x := self.x
  end
'''), C + "!p.bump()\ncheck\n!p.bump()\ncheck\n", None),
    ("311-enabled", proc(TWO, "", "not (self.u > 0 and self.oclIsEnabled())"), P, None),
    ("311-enabled-implies", proc(TWO, "", "(self.u > 0 and self.oclIsEnabled()) implies self.y > 5"), P, None),
    ("311-field", model(I + "(if Tuple{p = self.b, q = 1}.p then 1 else 2 endif) = 2"), B, None),
    ("class-map", model(I + "Map{1 |-> self.u}.keys()->size() = 1"), B, None),
    ("class-put", model(I + "Map{1 |-> 2}.put(2, self.u).get(1) = 2"), B, None),
    ("class-excludes", model(I + "self.s->excludes(1).isUndefined()"), B, None),
    ("class-count", model(I + "self.s->count(1) = 0"), B, None),
    ("class-forall", model(I + "(if self.s->forAll(e | e > 0) then 1 else 2 endif) = 2"), B, None),
    ("class-collect", model(I + "Set{1, 2}->collect(e | Set{e, 1, 2})->asSet()->size() = 1"), B, None),
    ("class-with", proc("label A: with v in Set{self.w} do self.y := if v then 1 else 2 endif end; label B: self.y := self.y", "", "self.y <> 2").replace("  u : Integer\noperations\n  process", "  u : Integer\n  w : Boolean\noperations\n  process"), P.replace("step q\n", "step q 1\n", 1), None),
    ("312-label", proc("label A: self.go(); label B: self.y := 1", "  go()\n  begin\n    self.y := 1; label G: self.y := 5\n  end\n", "self.y < 5"), P, "P::go(UNKNOWN_STATEMENT)"),
    ("313-clash", '@tla(init="c::setup", invariants="every-state")\nmodel M\n@tla(objects="1")\nclass c\nattributes\n  _a : Integer init: 0\noperations\n  setup()\n  begin\n    self._a := self._a\n  end\n  @tla(step="call")\n  bump()\n  begin\n    self._a := 1 - self._a\n  end\nend\nconstraints\ncontext a : c inv T: a._a < 2\n', "!new c('p')\n!p.setup()\ncheck\n", None),
    ("313-div", model(I + "Set{0, 1}->forAll(e | (1 div e) + 1 > 5 or e = e)"), B, None),
]
def use(d, f):
    r = subprocess.run(["java", "-jar", home + "/lib/use-gui.jar", "-H=" + home, "-nogui", "-nr", d + "/m.use", d + "/" + f], capture_output=True, text=True, stdin=subprocess.DEVNULL, timeout=200)
    return r.stdout + r.stderr
bad = 0
for name, text, cmds, required in CASES:
    d = f"{work}/{name}"; shutil.rmtree(d, ignore_errors=True); os.makedirs(d)
    open(d + "/m.use", "w").write(text); open(d + "/u.cmd", "w").write(cmds); open(d + "/t.cmd", "w").write(f"tla -check -tlc {jar} {d}/out\n")
    u, t = use(d, "u.cmd"), use(d, "t.cmd")
    open(d + "/u.txt", "w").write(u); open(d + "/t.txt", "w").write(t)
    marks = re.findall(r"^checking invariant .*?: ?(OK|FAILED|N/A)|^(N/A)", u, re.M)
    judged = "OK" if marks and all(a == "OK" for a, _ in marks) else "NOT OK"
    try: verdict = json.load(open(d + "/out/tla-verdict.json"))
    except (OSError, ValueError): verdict = {}
    passed = verdict.get("outcome") == "pass"
    error = re.search(r"^(?:Error|Warning): (tla: .*)", t, re.M)
    says = "pass" if passed else (error.group(1) if error else "no verdict")
    ok = passed == (judged == "OK") if required is None else not passed and required in t
    # A run that TLC cannot finish is no agreement, whatever USE says.
    ok = ok and "TLC_OUTPUT_UNKNOWN" not in t and bool(passed or error)
    print(f"{'ok  ' if ok else 'FAIL'} {name}: USE {judged}; plugin {says[:190]}")
    bad += not ok
    if not ok: print("FAIL " + name)
print("PASS live" if not bad else f"{bad} of {len(CASES)} cases differ")
sys.exit(bool(bad))
PY
