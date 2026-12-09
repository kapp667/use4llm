# Spec writer: unit U5, a `Map` type and literal in USE (kapp667/use4llm)

Read first, in full, and follow it except where this file says otherwise:
`$PLUGINS/.claude/skills/use-mode/briefs/brief-spec-use.md`.
This is a feature: the spec measures today's behavior and states the required behavior as claims.
`$S` = `$SCRATCH`.

## Goal
USE must never report success wrongly: every answer is right, or an explicit error. For work that
extends USE's language toward TLA+, the transformed USE is the reference and a hand-written TLA+
or PlusCal probe is the independent judge. The prototype decides one hypothesis cheaply: a TLA+
spec generated from a USE model means what the transformed USE does. Apply pstack's Laziness
Protocol (`$PSTACK/skills/principle-laziness-protocol/SKILL.md`):
cut the thinnest slice and refuse the rest with a message.

## The question
TLA+ models state with functions: `[p \in Proc |-> 0]`, `f[p]`, `DOMAIN f`,
`[f EXCEPT ![p] = 2]`, `a :> b` and `@@`. USE has no finite-map value. Read the roadmap section
`### U5` in `$PLUGINS/prototypes/use-to-tla/analysis/roadmap.md` (branch
`TLA+`): it proposes `Map(K, V)`, `Map{p in S | e}`, `Map{1 |-> 'a'}`, `->get`, `->keys`,
`->put` and a merge. Decide the thinnest slice that a TLC judge can check for a Map-valued
attribute, with a D4 triage that names the form chosen and the forms rejected (pstack
`blast-radius`: what existing models, tests and the grammar's other uses of `|`, `->`, `{` and
`Map` as an identifier it touches). Settle at least: the type's conformance and equality, how it
prints (`?` output) and orders keys, the value of `get` on a missing key (undefined, as TLC's
error on `f[x]` outside `DOMAIN f` must become explicit, never a silent value), and what
`put` returns. Leave `@@`, a function-set quantifier (U6) and anything else out unless the slice
needs it; say each refusal and its message.

Precedents: `units/u1-powerset/` and `units/u7-enabled/evidence/` in the plugins checkout show a
spec, triage, claims and probe for a change to USE's OCL.

## Your task
- Measure today's behavior on the fork at `$S/use-u5` (detached at origin/TLA+ de1eec7).
- Write `$S/u5/evidence/spec-u5.md` (behavior today, the semantics settled by the judge, the
  required behavior as claims with input and expected shell output, root cause and smallest
  change, found not fixed) and `$S/u5/evidence/triage.md` (the D4 triage).
- Write a hand-written TLA+ judge in `$S/u5/evidence/probes/` that uses the slice's TLA+ forms
  on a small model, and record TLC's states.
- Try the change in a scratch copy (not `$S/use-u5`), run the claims and the whole use-core
  suite and ShellIT there, and save the tried diff as `$S/u5/evidence/fix-1.diff`. Save each
  claim's measured output under `$S/u5/evidence/claims/out-try-*.txt` so the test writer copies
  expected lines from files, never by hand.

Build and run under `$S/forklock <command>`; never nest it. ShellIT:
`mvn -B -pl use-core,use-gui verify -Dtest=NONE -Dsurefire.failIfNoSpecifiedTests=false -Dit.test=ShellIT -DfailIfNoTests=false`.
`source $S/s3env.sh` gives `TLA2TOOLS`. Do not touch the ModelValidator.

Report under 300 words: the slice and the forms rejected, each step with its command and exit
code, and every bug found and not fixed, one line each.

Budget: $5
