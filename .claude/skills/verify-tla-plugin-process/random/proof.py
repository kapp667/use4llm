"""The verdict rules for body faults, on the messages of USE and of the plugin."""
import sys
sys.dont_write_bytecode = True
sys.path.insert(0, sys.path[0])
import judge as j

use = {"undef": "Error: The value of expression `self.it' is undefined. The step of p1 is undone.",
       "dup": "Error: Link `Rec' between (h,i1) already exist. The step of p1 is undone.",
       "end": "Error: The value of rValue `self.h.last' is undefined. The step of p1 is undone."}
plugin = {"undef": "W::run: the object of the assignment to Item::k is undefined",
          "dup": "W::run: the link of Rec has an undefined end or exists already",
          "end": "W::run: the link of Rec has an undefined end or exists already"}


def verdict(found, outcome, message=""):
    cls, detail = j.compare(found, 3, {"outcome": outcome, "message": message, "distinct_states": 3}, [],
                            {e[2]: ("p1 2",) for e in found})
    return cls, detail


bad = 0
for kind, line in use.items():
    found = {("error", "", line)}
    for other, message in [(None, "")] + list(plugin.items()):
        got, detail = verdict(found, "evaluation_error" if other else "pass", message)
        # dup and end share one message of the plugin, which names both faults
        want = "SILENT" if other is None else None if plugin[other] == plugin[kind] else "LOUD"
        bad += got != want
        print(f"USE {kind:5} plugin {other or 'pass':5} -> {got or 'agree'}" + ("" if got == want else f"  WANT {want}"))
    if kind == "undef":
        print("   SILENT detail:", verdict(found, "pass")[1][-120:])
got = verdict(set(), "evaluation_error", plugin["end"])[0]
bad += got != "LOUD"
print(f"USE none  plugin end   -> {got}")

await_use = "Error: Await condition `(self.it.k > 0)' is undefined. The step of p1 is undone."
for message, want in (("W::run: the condition of an await is undefined", None),
                      ("W::run: the object of the assignment to Item::k is undefined", "LOUD"), ("", "SILENT")):
    got = verdict({("error", "", await_use)}, "evaluation_error" if message else "pass", message)[0]
    bad += got != want
    print(f"USE await plugin {message[:30] or 'pass':30} -> {got or 'agree'}")
got = verdict({("error", "", use["undef"])}, "evaluation_error", "W::run: the condition of an await is undefined")[0]
bad += got != "ALARM"  # an await condition that USE never finds undefined
print(f"USE undef plugin await -> {got}")

# The invariant that fails above every refused step must be the one reported.
found = {("inv", "", "A"), ("error", "", await_use)}
deep = {"A": ("p1",), await_use: ("p1", "p1", "p1", "p1")}
for label, outcome, violated, trace, enabled, want in (
        ("missed", "evaluation_error", [], deep, False, True),
        ("reported", "invariant_violated", ["M::A"], deep, False, False),
        ("other name", "invariant_violated", ["M::B"], deep, False, True),
        ("same depth", "evaluation_error", [], {"A": ("p1",), await_use: ("p1",)}, False, False),
        ("one below, oclIsEnabled", "evaluation_error", [], {"A": ("p1",), await_use: ("p1", "p1")}, True, False)):
    got = bool(j.missed_invariant(found, {"outcome": outcome, "violated": violated}, trace, enabled))
    bad += got != want
    print(f"depth rule, {label}: {'SILENT' if got else 'no difference'}")

entry = lambda kind, status: {"kind": kind, "element": "W::X", "status": status, "code": "C"}
for kind, want in (("invariant", {"X": "C"}), ("operation", {})):
    got = j.dropped_invariants({"outcome": "pass", "slice": [entry(kind, "removed")]})
    bad += got != want
    print(f"removed {kind}: compared without it: {bool(got)}")
sys.exit(1 if bad else 0)
