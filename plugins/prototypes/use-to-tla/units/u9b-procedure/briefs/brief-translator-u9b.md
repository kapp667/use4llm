# Translator unit U9b: PlusCal procedures from USE calls inside a process step

Read first, in full, and follow it except where this file says otherwise:
`$SCRATCH/w-u9b/.claude/skills/use-mode/briefs/brief-tla-translator.md`
(the shared rules of the translator units). `$SCRATCH` is
`$SCRATCH`.
The closest precedent is U9a: `prototypes/use-to-tla/units/u9a-process/` (briefs, evidence),
`analysis/phase-s/run-u9a.sh` and `analysis/phase-s/u9a/`, and the U9a code in `Split.java` and
`Ops.java`. Read the playbook section 4 of
`.claude/skills/tla-reference/playbooks/pluscal.md` (procedures, rules 22 to 24) before you write the stack.

## What is new
USE now has procedures (fork branch `TLA+` f8e9f7c, built in `USE_FORK`), with no new syntax.
Inside a process step, a call to an operation whose body holds a label is a PlusCal procedure call:
- the call enters the operation in the caller's step, and the step ends at the procedure's first
  label (PlusCal's `call`);
- the procedure's labels, labelled `while` turns, `goto` and false `await` cut steps as in a
  process body; its parameters and `declare` locals are one frame on the process's stack of calls;
- the end of the body is `return`: the caller runs on in the same step to its next label, `goto`,
  loop turn end or body end;
- a callee with no label still runs whole inside the step, as in U9a.
The spec with the semantics, the claims, the comparison rule and the expected judge states:
`$SCRATCH/u9b/evidence/spec-u9b.md`, sections 2 and 5. Its PlusCal probes, measured by the spec
writer: `$SCRATCH/u9b/evidence/probes/Proc.tla` (39 states, both done only with `n = 2`) and
`ProcRace.tla` (19 states, the lost update `n = 1` with both done). Its USE toys and command files
are in `$SCRATCH/u9b/evidence/claims/`. The fork skill `verify-process` already proves that USE
reaches exactly the TLC states of both probes.

## Your unit
Roadmap section `### U9`, the `PlusCal procedure/call/return` row only. U9c (`INSTANCE ... WITH`,
the refinement map) is out. Cut the thinnest slice that decides the hypothesis for procedures:
- Each process gets a stack, a function of the process to a sequence of records holding the
  return pc, the procedure name and the frame (parameters, `declare` locals, the callee object).
  `pc[self]` moves to the procedure's first label on a call; the end of the body pops the record
  and the caller runs on to its next step end in the same action, as USE does.
- A procedure's labels become actions with `self`, like a process body's (reuse `Split`).
- Refuse, with a message, every model the slice does not place. At least: recursion (direct or
  through other procedures), a procedure with a result type, a procedure whose body does not start
  with a label, and any procedure call that rules 18 and 19 do not allow. USE checks rules 18 and
  19 only when a call runs, so a call on a branch the run did not take passes USE; the translator
  must check them on every procedure call statically (spec section 6, issue use4llm#40). Never drop
  a construct.
Tick the roadmap box of this row and the protocol's U9b box only with their evidence, and flip the
inventory row with a note. Append first the row of `$SCRATCH/u9b/lead-log-rows.tsv` to
`tla-protocol-log.tsv` as it is, then one 8-field row per decision of yours.

## Checks (in addition to the shared ones)
Script `analysis/phase-s/run-u9b.sh <out>`, judges in `analysis/phase-s/u9b/`: the spec's probes
`Proc` and `ProcRace`, translated with `pcal.trans`, as hand-written judges. Assert:
- USE (every schedule of `step` commands that covers every judge state, in as few USE runs as
  possible), the generated spec and the judge reach the same states, projected with the
  comparison rule of spec section 2 (pc per process, the procedure on top of the stack, shared
  variables; procedure locals only while the procedure is open);
- `ProcRace` reaches `n = 1` with both processes done in all three, and `Proc` never does;
- broken variants built in the out dir, each failing the comparison: the callee written inline
  (U9a's reading), one stack shared by both processes, and a return that does not run the caller
  on to its next label;
- each refusal above prints its message on a small toy.
Add the step to `ci/tla-ci.sh` after `run-u9a.sh`. Run `run-u9a.sh` and `run-g1.sh` again: they
must pass unchanged. Run the whole `tla-ci.sh` once at the end, in the background (about 15
minutes), deleting each step's output folder once it passes: the disk is small.

## Where, overrides
- Worktree: `$SCRATCH/w-u9b`, branch `u9b-translator` (from origin/TLA+ a539381). Commit there;
  do not push.
- Env: `source $SCRATCH/s3env.sh`. `USE_FORK` is at fork `TLA+` f8e9f7c and built; do not change
  its sources. `use -nogui -nr` reads stdin: close it.
- Keep each file's line endings, and new files LF.
- If you stop at your budget, commit what passes and report what is left, step by step.

Budget: $7
