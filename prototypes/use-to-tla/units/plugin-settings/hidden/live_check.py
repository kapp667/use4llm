"""The cases and the judge of live-check.sh. Usage: live_check.py <USE home> <tla2tools.jar> <empty folder>"""
import json, os, shutil, subprocess, sys
from concurrent.futures import ThreadPoolExecutor

HOME, TLC, WORK = sys.argv[1:4]
TANK = '''@tla(init="Tank::fill")
model Water
%(top)s
@tla(objects="1")
class Tank
attributes
  level : Integer init: 0
operations
  fill()
  begin
    self.level := 1
  end
  %(query)s
  dry() : Boolean = self.level = 7
  @tla(step="call")
  drain()
  begin
    self.level := 0
  end
  pre some: self.level > 0
end
constraints
context Tank
  %(inv)s
  inv bounded: self.level <= 1
'''
STATION = '''@tla(init="Pump::on")
model Station
@tla(objects="1")
class Pump
attributes
  runs : Boolean init: false
operations
  on()
  begin
    self.runs := true
  end
  @tla(step="call")
  toggle()
  begin
    self.runs := not self.runs
  end
end
class Spare
operations
  @tla(property="always")
  ready() : Boolean = true
end
'''
OFFICE = '''@tla(init="Desk::open")
model Office
constants
  Seats : Integer
assume Enough: Seats >= 2
@tla(objects="1")
class Desk
attributes
  used : Integer init: 0
operations
  open()
  begin
    self.used := 1
  end
  @tla(step="call")
  sit()
  begin
    self.used := self.used + 1
  end
  pre room: self.used < Seats
end
'''


def tank(query="", inv="", top="", init=None):
    text = TANK % {"query": query, "inv": inv, "top": top}
    return text.replace('init="Tank::fill"', f'init="{init}"') if init else text


CHECK = f"tla -check -tlc {TLC} out"
CASES = {
    "near": (tank('@Tal(leadsTo="dry")'), [CHECK]),
    "near-nokey": (tank(inv="@TLC()"), [CHECK]),
    "near-word": (tank(top='@tlaPlus(objects="2")\nclass Extra\nend'), [CHECK]),
    "foreign-setting": (tank('@verify(mode="x", property="eventually")'), [CHECK]),
    "foreign": (tank('@Monitor(isQuery="true", value="7")', '@Test(name="b", test="c")'), [CHECK]),
    "foreign-generic": (tank('@probe(property="speed", view="front", step="4")'), [CHECK]),
    "key-query": (tank('@verify(leadsT="dry")'), [CHECK]),
    "key-invariant": (tank(inv='@mark(att="quiescent")'), [CHECK]),
    "key-operation": (tank().replace("  drain()", '  @note(anlge="true")\n  drain()'), [CHECK]),
    "key-class": (tank(top='@fix(objcts="3")\nclass Extra\nend'), [CHECK]),
    "key-prefix": (tank().replace("@tla(init", '@gen(bond_Integer="0..1")\n@tla(init'), [CHECK]),
    "key-near-miss": (tank('@verify(leadsT="bike", propertis="fast")', '@mark(it="home", ata="5")').replace("  drain()", '  @note(fairy="weakly", ste="up")\n  drain()'), [CHECK]),
    "plain": (tank('@tla(leadsTo="dry")').replace("self.level = 7", "self.level = 0"), [CHECK]),
    "empty": (tank("@tla()"), [CHECK]),
    "datatype": (tank(top='dataType Litre\noperations\n  Litre(v : Integer)\n  @tla(property="eventually")\n  big() : Boolean = true\nend'), [CHECK]),
    "signal": (tank(top='signal Alarm\nattributes\n  @tla(step="call")\n  code : Integer\nend'), [CHECK]),
    "init-query": (tank(init="Tank::dry"), [CHECK]),
    "init-nobody": (tank(init="Tank::idle").replace("  @tla(step", "  idle()\n  @tla(step"), [CHECK]),
    "jar-relative": (tank(), ["tla -check -tlc tools/t.jar out"]),
    "jar-space": (tank(), ['tla -check -tlc "my tools/t.jar" out']),
    "jar-missing": (tank(), ["tla -check -tlc tools/absent.jar out"]),
    "jar-none": (tank(), ["tla -check out"]),
    "use-option": (tank(), [f"tla -check -jar {TLC} out"]),
    "use-swallow": (tank(), ["tla -tlc -check out"]),
    "use-number": (tank(), ["tla -timeout 5s out"]),
    "use-two": (tank(), ["tla out other"]),
    "use-expect": (tank(), [f"tla -check -tlc {TLC} -expect none.txt out"]),
    "constants": (OFFICE, ["constants Seats = 1", CHECK]),
    "constants-good": (OFFICE, ["constants Seats = 3", CHECK]),
    "removed-setting": (STATION, [CHECK]),
    "quiet-violation": (tank().replace("<= 1", "<= 0"), [CHECK]),
    "removed-reason": (tank().replace("level : Integer init: 0", "level : Integer init: 0\n  size : Real init: 1.5"), [CHECK]),
}


class Run:
    def __init__(self, name):
        model, lines = CASES[name]
        self.dir = d = os.path.join(WORK, name)
        for sub in ("tools", "my tools"):
            os.makedirs(os.path.join(d, sub))
            shutil.copy(TLC, os.path.join(d, sub, "t.jar"))
        with open(os.path.join(d, "m.use"), "w") as f:
            f.write(model)
        with open(os.path.join(d, "s.cmd"), "w") as f:
            f.write("\n".join([*lines, "exit", ""]))
        p = subprocess.run(["java", "-Djava.util.prefs.userRoot=" + d, "-jar", HOME + "/lib/use-gui.jar", "-H=" + HOME, "-nogui", "-nr", "-q", "m.use", "s.cmd"],
                           cwd=d, capture_output=True, text=True, stdin=subprocess.DEVNULL)
        self.status = p.returncode
        self.out = [l for l in p.stdout.splitlines() if l.strip()]
        self.err = [l for l in p.stderr.splitlines() if l.strip() and not l.startswith("Picked up")]
        v = os.path.join(d, "out", "tla-verdict.json")
        self.verdict = json.load(open(v)) if os.path.exists(v) else None


def refused(r, code, site, *words, status=4):
    if r.status != status:
        return f"status {r.status}, expected {status}"
    lines = [l for l in r.err if l.startswith(f"Error: tla: {code} ")]
    if not lines:
        return f"no {code} line on stderr: {r.err}"
    if not lines[0].startswith(f"Error: tla: {code} {site}"):
        return f"the line does not name {site}: {lines[0]}"
    for w in words:
        if w not in lines[0]:
            return f"the line lacks {w!r}: {lines[0]}"
    if r.verdict is not None and code not in [x["code"] for x in r.verdict.get("refusals", [])]:
        return f"the verdict file lacks {code}"
    return None


def passed(r, others=None):
    if r.status != 0 or r.verdict is None or r.verdict["outcome"] != "pass":
        return f"status {r.status}, verdict {r.verdict and r.verdict['outcome']}, expected a pass"
    if r.verdict.get("other_annotations") != others:
        return f"other_annotations is {r.verdict.get('other_annotations')}, expected {others}"
    return f"a -q pass prints {r.out + r.err}" if r.err or r.out else None


def usage(r, *words):
    problem = refused(r, "TLA_USAGE", "", *words, "usage: tla ", "[-expect <file>]")
    if problem is None and any(os.path.exists(os.path.join(r.dir, x)) for x in ("out", "other")):
        return "a usage error left an output folder"
    return problem


def violation(r):
    if r.status != 12 or r.verdict is None or r.verdict["outcome"] != "invariant_violated":
        return f"status {r.status}, expected an invariant violation"
    good = len(r.err) == 1 and r.err[0].startswith("Error: tla: INVARIANT_VIOLATED ") and "bounded" in r.err[0]
    return None if good else f"stderr is {r.err}"


def constants(r):
    problem = refused(r, "CONSTANTS_UNSET", "Office", "Seats", "sets none when it reports an error", status=2)
    return problem or (None if r.verdict and r.verdict["exit_status"] == 4 else "exit_status is not 4")


def removed_setting(r):
    problem = refused(r, "SETTING_READS_REMOVED", "Spare::ready", 'property="always"', "Spare::ready")
    return problem or (f"the line prints a Java record: {r.err}" if "Always[" in "".join(r.err) else None)


def removed_reason(r):
    size = [e for e in (r.verdict or {}).get("slice", []) if e["element"] == "Tank::size"]
    if not size or size[0]["status"] != "removed":
        return f"Tank::size is not removed: {size}"
    return None if " " in size[0].get("message", "") else f"no reason next to the code: {size[0]}"


CLAIMS = [
    ("PS-1", [("near", lambda r: refused(r, "SETTING_NOT_READ", "Tank::dry", "@Tal", "@tla")),
              ("near-nokey", lambda r: refused(r, "SETTING_NOT_READ", "Tank::bounded", "@TLC")),
              ("near-word", lambda r: refused(r, "SETTING_NOT_READ", "Extra", "@tlaPlus"))]),
    ("PS-2", [("foreign-setting", lambda r: refused(r, "SETTING_NOT_READ", "Tank::dry", "@verify", 'property="eventually"'))]),
    ("PS-3", [("foreign", lambda r: passed(r, ["@Monitor on Tank::dry", "@Test on Tank::bounded"])),
              ("foreign-generic", lambda r: passed(r, ["@probe on Tank::dry"]))]),
    ("PS-4", [("empty", lambda r: refused(r, "SETTING_NOT_READ", "Tank::dry", "@tla", "no setting"))]),
    ("PS-5", [("datatype", lambda r: refused(r, "SETTING_WRONG_ELEMENT", "Litre::big", "property")),
              ("signal", lambda r: refused(r, "SETTING_WRONG_ELEMENT", "Alarm::code", "step"))]),
    ("PS-6", [("init-query", lambda r: refused(r, "SETTING_UNRESOLVED", "Water", "Tank::dry", "body")),
              ("init-nobody", lambda r: refused(r, "SETTING_UNRESOLVED", "Water", "Tank::idle", "body"))]),
    ("PS-7", [("jar-relative", passed), ("jar-space", passed),
              ("jar-missing", lambda r: refused(r, "TLC_JAR_MISMATCH", os.path.realpath(r.dir) + "/tools/absent.jar"))]),
    ("PS-8", [("use-option", lambda r: usage(r, "-jar")), ("use-swallow", lambda r: usage(r, "-tlc", "-check")),
              ("use-number", lambda r: usage(r, "5s")), ("use-two", lambda r: usage(r, "other")), ("use-expect", lambda r: usage(r, "none.txt"))]),
    ("PS-9", [("quiet-violation", violation)]),
    ("PS-10", [("constants", constants), ("constants-good", passed)]),
    ("PS-11", [("removed-setting", removed_setting)]),
    ("PS-12", [("jar-none", lambda r: refused(r, "TLC_JAR_MISMATCH", "no -tlc"))]),
    ("PS-13", [("removed-reason", removed_reason)]),
    ("PS-14", [("plain", passed)]),
    ("PS-15", [("key-query", lambda r: refused(r, "SETTING_NOT_READ", "Tank::dry", "@verify", "'leadsT'", "'leadsTo'")),
               ("key-invariant", lambda r: refused(r, "SETTING_NOT_READ", "Tank::bounded", "@mark", "'att'", "'at'")),
               ("key-operation", lambda r: refused(r, "SETTING_NOT_READ", "Tank::drain", "@note", "'anlge'", "'angle'")),
               ("key-class", lambda r: refused(r, "SETTING_NOT_READ", "Extra", "@fix", "'objcts'", "'objects'")),
               ("key-prefix", lambda r: refused(r, "SETTING_NOT_READ", "Water", "@gen", "'bond_Integer'", "'bound_Integer'")),
               ("key-near-miss", lambda r: passed(r, ["@note on Tank::drain", "@verify on Tank::dry", "@mark on Tank::bounded"]))]),
]

with ThreadPoolExecutor(2) as pool:
    runs = dict(zip(CASES, pool.map(Run, CASES)))
bad = 0
for claim, checks in CLAIMS:
    problems = [f"{name}: {p}" for name, judge in checks if (p := judge(runs[name]))]
    bad += bool(problems)
    print(f"FAIL {claim} " + "; ".join(problems) if problems else f"PASS {claim}")
sys.exit(1 if bad else 0)
