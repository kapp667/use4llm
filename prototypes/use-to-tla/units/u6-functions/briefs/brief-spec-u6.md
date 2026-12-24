# Spec writer: unit U6, a quantifier over a function set in USE (kapp667/use4llm)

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
TLA+ quantifies over function sets: `\E f \in [S -> T] : P(f)` and `[S -> T]` as a set. Unit U5
gave USE `Map(K, V)`, the literal `Map{k |-> v, ...}`, `->get`, `->keys` and `->put` (fork PR 51;
its spec, triage and claims are in `$PLUGINS/prototypes/use-to-tla/units/u5-map/`
on branch `TLA+`). Read the roadmap section `### U6` in
`$PLUGINS/prototypes/use-to-tla/analysis/roadmap.md`: it proposes
`exists f : Map(S, T) | ...` ranging over every Map from `S` to `T`.

Decide the thinnest form that a TLC judge can check, with a D4 triage that names the form chosen
and the forms rejected (pstack `blast-radius`: the grammar's existing quantifier and iterator
forms, such as `S->exists(x | e)`, declared iterator variable types, and what existing models and
tests they touch). Candidates include an operation that builds the set of all total maps, such as
`S->functions(T)` or `Map(S, T)->allInstances()`-like forms, used with the existing `->exists`
and `->forAll`, versus a new quantifier syntax. Settle at least: total maps only (domain exactly
`S`, as TLA+'s `[S -> T]`), the domain and range types allowed, the result on an empty domain
(`[{} -> T]` has one element, the empty function; say what USE does given that U5 refuses the
empty literal), how the result prints and orders, the size bound and the explicit error past it
(never a silent truncation), and undefined elements. Leave out anything the slice does not need,
and say each refusal and its message.

Precedents: `units/u1-powerset/` (an OCL operation that enumerates subsets, with a size bound) and
`units/u5-map/` in the plugins checkout show a spec, triage, claims and probe for a change to USE's
OCL.

## Your task
- Measure today's behavior on the fork at `$S/use-u6` (detached at origin/TLA+ 100ca91).
- Write `$S/u6/evidence/spec-u6.md` (behavior today, the semantics settled by the judge, the
  required behavior as claims with input and expected shell output, root cause and smallest
  change, found not fixed) and `$S/u6/evidence/triage.md` (the D4 triage).
- Write a hand-written TLA+ judge in `$S/u6/evidence/probes/` that uses `[S -> T]` and
  `\E f \in [S -> T]` on a small model with a 2-element domain, and record TLC's results.
- Try the change in a scratch copy (not `$S/use-u6`), run the claims and the whole use-core
  suite and ShellIT there, and save the tried diff as `$S/u6/evidence/fix-1.diff`. Save each
  claim's measured output under `$S/u6/evidence/claims/out-try-*.txt` so the test writer copies
  expected lines from files, never by hand. ShellIT pairs exist up to t253.

Build and run under `$S/forklock <command>`; never nest it. ShellIT:
`mvn -B -pl use-core,use-gui verify -Dtest=NONE -Dsurefire.failIfNoSpecifiedTests=false -Dit.test=ShellIT -DfailIfNoTests=false`.
`source $S/s3env.sh` gives `TLA2TOOLS`. Do not touch the ModelValidator. Delete your scratch
copy's `target/` folders when you finish; the disk is small.

Report under 300 words: the form and the forms rejected, each step with its command and exit
code, and every bug found and not fixed, one line each.

Budget: $4.5
