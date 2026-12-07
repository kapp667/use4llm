# Translator unit U9a, redo 1: close the findings of the closing TLA+ check

Read first, in full: `$SCRATCH/u9a/brief-translator-u9a.md` (the original brief of this unit; its
rules, checks and overrides still hold) and the shared brief it names. `$SCRATCH` is
`$SCRATCH`.

## Why
The owner's rule: when the closing blind TLA+ check of a unit finds a weakness in TLA+
conformance, the unit is reopened until it is fixed. The first round on U9a (commit `adf7c18`,
branch `u9a-translator` in `$SCRATCH/w-u9a`) returned REDO with two blocking findings. The prior
agent's report is summarized below; its work is your starting point. Commit on top of it.

## Prior work
`adf7c18` translates a USE process class into a multiprocess spec (`Split.java`, `Ops.java`),
with `analysis/phase-s/run-u9a.sh` and judges `u9a/Race.tla`, `Locked.tla`, `Loop.tla`; `run-u9a.sh`
prints `U9a OK` and the full `tla-ci.sh` passes.

## Findings to fix (probes in `$SCRATCH/u9a/review-1/p/`, generated with `review-1/gen.sh`)
1. Blocking. A model can create processes after Init without a refusal. `Split.processes()` skips
   the init operation by name and looks only for `new` written directly in a body. Probe `p/sp/`:
   race.use plus `@tla(step="call") more() begin self.setup() end`. The spec translates with 0
   refused, `Inc3` and `Inc4` stay at `"Read"`, while USE steps `Inc3` to done. Fix: refuse every
   step operation whose calls can reach a `new` of a process class, through any chain of calls,
   init included when a step calls it. Add `p/sp` as a refusal case of `run-u9a.sh`.
2. Blocking. Decision of the lead (class D2, append it as a log row): in a process body, the
   translator refuses an `await` that is not the first statement of its step, that is an await
   preceded in the same step by any statement, with a message that tells the author to put a
   label right before the await. Reason: USE keeps what the step ran before a false await, and
   PlusCal blocks the whole step (`tla-reference` `pluscal.md` rule 2,
   `examples/pluscal/await_blocks_whole_step`), so only an await at the head of a step means the
   same in both. Probe `p/aw/` (`label A: self.c.n := 1; await self.c.free; self.c.n := 2`) must be
   refused; the same body with `label W:` before the await must translate and match the PlusCal
   judge `p/aw/judge/AwJ.tla` written with the label. Add both to `run-u9a.sh`.
3. Not blocking, fix it. A process spec checked with `checkDeadlock="true"` reports a false
   deadlock when every process is done: the spec has no `Terminating` disjunct
   (`pluscal.md` rule 27). Add it when every process of every process set is at `'done'`, as
   PlusCal does, and show on `p/dl/` that TLC no longer reports a deadlock there, while a model
   whose processes block on an await forever still reports one.
4. Not blocking, fix it. No toy covers `goto` or an unlabelled statement after a labelled
   `while`. Add the reviewer's `p/wx/` (labelled while, a statement after it, `goto Start`) as a
   toy compared with a hand-written PlusCal judge on the same states as the other toys.

Keep the three broken variants failing, add one for finding 1 (the old check by name and direct
`new` only) and one for finding 2 (the await refusal removed), each failing its case.

## Checks
`run-u9a.sh` prints `U9a OK`; run the whole `tla-ci.sh` once at the end, in the background, and
read its last line before you report: `ALL TLA CHECKS PASS`. Delete its out dir after. One
commit on top of `adf7c18`.

Budget: $5
