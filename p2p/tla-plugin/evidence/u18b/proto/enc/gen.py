"""gen.py OUTDIR ENUM NAV PRE POST FAULT: twophase.use by hand in the emitter's style. Each argument picks one encoding.
ENUM string|value; NAV pairs|func; PRE assert|guard; POST assert|property|none; FAULT -|noawait|badpost|noabort"""
import sys
out, ENUM, NAV, PRE, POST, FAULT = sys.argv[1:7]
en = {"P": ["working", "prepared", "committed", "aborted"], "M": ["init", "committed", "aborted"]}
full = {"P": "ParticipantStatus", "M": "ManagerStatus"}
def E(t, v): return f'"{full[t]}::{v}"' if ENUM == "string" else f"{full[t]}_{v}"
W, PR, PC, PA = (E("P", x) for x in en["P"]); MI, MC, MA = (E("M", x) for x in en["M"])
if NAV == "pairs":
    navdefs = '''SetOf1(assoc, x) == IF x = Undef THEN Undef ELSE {p[2] : p \\in {q \\in assoc : q[1] = x}}
OneOf2(assoc, x) == IF x = Undef THEN Undef ELSE LET s == {p[1] : p \\in {q \\in assoc : q[2] = x}} IN IF s = {} THEN Undef ELSE IF Cardinality(s) > 1 THEN Assert(FALSE, "several objects at an end of multiplicity 1") ELSE CHOOSE y \\in s : TRUE'''
    parts = lambda x, P="Participation": f"SetOf1({P}, {x})"
    mgr = "OneOf2(Participation, r)"
    pinit = "{<<TM_1, r>> : r \\in RM_Pool}"
    subs = "Recorded \\subseteq Participation"
    mult = "\\A x \\in RM_Pool : Cardinality({y \\in {TM_1} : <<y, x>> \\in Participation}) = 1"
    rec = lambda P: f"SetOf1({P}, r)"
    ins = lambda P: f"({P} \\union {{<<r, rm>>}})"
    r0 = "{}"
else:
    navdefs = "SetOf1(f, x) == {y \\in DOMAIN f : f[y] = x}"
    parts = lambda x, P="Participation": f"SetOf1({P}, {x})"
    mgr = "Participation[r]"; pinit = "[r \\in RM_Pool |-> TM_1]"; r0 = "[r \\in RM_Pool |-> Undef]"
    subs = "\\A x \\in RM_Pool : Recorded[x] = Undef \\/ Recorded[x] = Participation[x]"; mult = "\\A x \\in RM_Pool : Participation[x] # Undef"
    rec = lambda P: f"SetOf1({P}, r)"; ins = lambda P: f"[{P} EXCEPT ![rm] = r]"
def rule(old, new):
    return f'''LET moved == {{m \\in RM_Pool : {new}[m] # {old}[m]}} IN Cardinality(moved) <= 1 /\\ \\A m \\in moved : ({old}[m] = {W} /\\ {new}[m] = {PR}) \\/ ({old}[m] = {PR} /\\ {new}[m] = {PC} /\\ \\A o \\in RM_Pool : {old}[o] \\in {{{PR}, {PC}}}) \\/ ({old}[m] \\in {{{W}, {PR}}} /\\ {new}[m] = {PA} /\\ \\A o \\in RM_Pool : {old}[o] # {PC})'''
def call(name, wait, pre, lets, post, primes, un):
    if FAULT == "noawait" and name in ("rcvCommitMsg", "commit"): wait = "TRUE"
    g = f'Assert({pre}, "precondition of {name}")' if PRE == "assert" else pre
    new = "RM_status_1" if "RM_status_1" in lets else "RM_status"
    chk = "TRUE"
    if POST == "assert":
        chk = f'Assert({post}, "postcondition of {name}") /\\ Assert({rule("RM_status", new)}, "postcondition FollowsCommitRule of {name}")'
    return f"  /\\ {wait}\n  /\\ {g}\n  /\\ {lets}\n     /\\ {chk}\n     /\\ {primes}\n     /\\ UNCHANGED <<{un}, Participation, pc>>\n"
ST = lambda v: f"LET RM_status_1 == [RM_status EXCEPT ![r] = {v}] IN"
TS = lambda v: f"LET TM_status_1 == [TM_status EXCEPT ![r] = {v}] IN"
bad = PA if FAULT != "badpost" else PC
A = {}
A["prepare(r)"] = call("prepare", f"RM_status[r] = {W}", f"RM_status[r] = {W}", ST(PR) + " LET ann_1 == [ann EXCEPT ![r] = TRUE] IN", f"RM_status_1[r] = {PR} /\\ ann_1[r]", "RM_status' = RM_status_1 /\\ ann' = ann_1", "TM_status, Recorded")
A["chooseToAbort(r)"] = call("chooseToAbort", f"RM_status[r] = {W}", f"RM_status[r] = {W}", ST(bad), f"RM_status_1[r] = {PA} /\\ ~ann[r]" if FAULT != "badpost" else "TRUE", "RM_status' = RM_status_1", "ann, TM_status, Recorded")
A["rcvCommitMsg(r)"] = call("rcvCommitMsg", f"TM_status[{mgr}] = {MC}", f"TM_status[{mgr}] = {MC}", ST(PC), f"RM_status_1[r] = {PC}", "RM_status' = RM_status_1", "ann, TM_status, Recorded")
A["rcvAbortMsg(r)"] = call("rcvAbortMsg", f"TM_status[{mgr}] = {MA}", f"TM_status[{mgr}] = {MA}", ST(PA), f"RM_status_1[r] = {PA}", "RM_status' = RM_status_1", "ann, TM_status, Recorded")
A["rcvPrepared(r, rm)"] = call("rcvPrepared", f"TM_status[r] = {MI} /\\ ann[rm]", f"TM_status[r] = {MI} /\\ ann[rm]", f"LET Recorded_1 == IF rm \\notin {rec('Recorded')} THEN {ins('Recorded')} ELSE Recorded IN", f"{rec('Recorded_1')} = {rec('Recorded')} \\union {{rm}}", "Recorded' = Recorded_1", "RM_status, ann, TM_status")
A["commit(r)"] = call("commit", f"TM_status[r] = {MI} /\\ {rec('Recorded')} = {parts('r')}", f"TM_status[r] = {MI} /\\ {rec('Recorded')} = {parts('r')}", TS(MC), f"TM_status_1[r] = {MC}", "TM_status' = TM_status_1", "RM_status, ann, Recorded")
A["abort(r)"] = call("abort", f"TM_status[r] = {MI}", f"TM_status[r] = {MI}", TS(MA), f"TM_status_1[r] = {MA}", "TM_status' = TM_status_1", "RM_status, ann, Recorded")
if FAULT == "noabort": del A["abort(r)"]
ev = [E(t, v) for t in en for v in en[t]] if ENUM == "value" else []
s = f'''---- MODULE T ----
EXTENDS Integers, Sequences, FiniteSets, TLC
CONSTANTS {", ".join(["Undef", "TM_1", "RM_1", "RM_2", "RM_3"] + ev)}
RM_Pool == {{RM_1, RM_2, RM_3}}
VARIABLES RM_status, ann, TM_status, Participation, Recorded, pc
vars == <<RM_status, ann, TM_status, Participation, Recorded, pc>>
{navdefs}
Init == RM_status = [r \\in RM_Pool |-> {W}] /\\ ann = [r \\in RM_Pool |-> FALSE] /\\ TM_status = [r \\in {{TM_1}} |-> {MI}] /\\ Participation = {pinit} /\\ Recorded = {r0} /\\ pc = "Act"
''' + "\n".join(f"{k} ==\n{v}" for k, v in A.items()) + "\n"
rmacts = ["prepare", "chooseToAbort", "rcvCommitMsg", "rcvAbortMsg"]
tmacts = [f"(\\E rm \\in {parts('r')} : rcvPrepared(r, rm))", "commit(r)"] + (["abort(r)"] if "abort(r)" in A else [])
s += "RM_run(r) == " + " \\/ ".join(a + "(r)" for a in rmacts) + "\nTM_run(r) == " + " \\/ ".join(tmacts)
s += f'''
Next == (\\E r \\in RM_Pool : RM_run(r)) \\/ (\\E r \\in {{TM_1}} : TM_run(r))
Spec == Init /\\ [][Next]_vars
NoDeadlock == \\A tm \\in {{TM_1}} : ENABLED TM_run(tm) \\/ \\E rm \\in {parts('tm')} : ENABLED RM_run(rm)
TPTypeOK == \\A tm \\in {{TM_1}} : TM_status[tm] # Undef /\\ {parts('tm', 'Recorded')} \\subseteq {parts('tm')} /\\ \\A rm \\in {parts('tm')} : RM_status[rm] # Undef /\\ ann[rm] # Undef
Consistent == \\A a, b \\in RM_Pool : ~(RM_status[a] = {PA} /\\ RM_status[b] = {PC})
Recorded_subsets == {subs}
Mult == {mult}
FollowsCommitRule == [][{rule("RM_status", "RM_status'")}]_vars
====
'''
open(out + "/T.tla", "w").write(s)
invs = ["NoDeadlock", "TPTypeOK", "Consistent", "Recorded_subsets", "Mult"]
if len(sys.argv) > 7: invs = [i for i in invs if i not in sys.argv[7].split(",")]
open(out + "/T.cfg", "w").write("SPECIFICATION Spec\nCHECK_DEADLOCK FALSE\nCONSTANTS\n" + "\n".join(f" {c} = {c}" for c in ["Undef", "TM_1", "RM_1", "RM_2", "RM_3"] + ev) + "\n" + "".join(f"INVARIANT {i}\n" for i in invs) + ("PROPERTY FollowsCommitRule\n" if POST == "property" else ""))
