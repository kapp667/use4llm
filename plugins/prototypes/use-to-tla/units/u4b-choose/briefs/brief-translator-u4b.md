# Translator unit U4b: `CHOOSE` from `any` on an unordered collection

Read first, in full, and follow it except where this file says otherwise:
`$SCRATCH/w-u4b/.claude/skills/use-mode/briefs/brief-tla-translator.md`
(the shared rules of the translator units). `$SCRATCH` is
`$SCRATCH`.
The closest precedent is `prototypes/use-to-tla/units/u4a-either/` with its
`analysis/phase-s/run-u4a.sh`. Read the `tla-reference` playbook
`.claude/skills/tla-reference/playbooks/tla.md` on `CHOOSE`, and the TLC playbook on how TLC
evaluates it.

## What is new
Nothing changes in USE. OCL's `S->any(x | p)` already evaluates in USE. Today the translator writes
it on a sequence only (`Translator.java:518`), and refuses it on a Set or a Bag
(`Translator.java:522`). Inventory row `CHOOSE x \in S` has the probe `expr:op_choose_any_set`.

The decision and its claim are in `$SCRATCH/u4b/evidence/triage.md`. Read it in full. In short:
- Write `S->any(x | p)` on a Set or a Bag as `IF \E x \in S : p THEN CHOOSE x \in S : p ELSE Undef`.
- The unit claims agreement only for properties whose value does not depend on the element
  picked.

## Your unit
This unit covers the roadmap section `### U4`, the `CHOOSE x \in S` row, TLA+ side only. Make the
thinnest slice: the translation above, in invariants and in SOIL operation bodies wherever
`Translator` writes expressions. Refuse with a message what the slice does not place. Never drop
a construct.

Tick the roadmap's remaining U4 boxes and add a ticked U4b sub-box to the protocol, both only with
their evidence. Flip the inventory row with a note. Append first the row of
`$SCRATCH/u4b/lead-log-rows.tsv` to `tla-protocol-log.tsv` as it is, then one 8-field row per
decision of yours.

## Checks (in addition to the shared ones)
Write the script `analysis/phase-s/run-u4b.sh <out>`, with its judge in `analysis/phase-s/u4b/`:
a hand-written TLA+ module that uses `CHOOSE`. The script asserts:
- on a small model, for example a Set attribute and an invariant that uses
  `s->any(x | x > k)` in a choice-independent way such as `s->any(x | x > k) > k`, USE and TLC
  on the generated spec give the same value in every state of the model's state space. A
  translator unit already compares invariant values per state; reuse that harness if one fits;
- an empty match gives `Undef` on both sides, and USE prints the value as undefined;
- a measured note on whether TLC's `CHOOSE` and USE's `any` pick the same element on the
  script's sets. Print it, and do not assert it;
- the probe `expr:op_choose_any_set` now translates;
- a broken variant built in the out dir changes a verdict: a translation that drops the `IF`
  guard, so the empty match no longer gives `Undef`.

Add the step to `ci/tla-ci.sh` after `run-u4a.sh`. Run `run-u4b.sh` and `run-u4a.sh` locally,
each under `flock $SCRATCH/fork.lock`, and delete their output once they pass. Do not run the
full `tla-ci.sh`. The GitHub CI runs it on the PR.

Add one row or line to the README for `units/u4b-choose/`. The lead creates that folder at the
close. It is a translator change, not a USE language change, so it goes in the list of
translator-only units, or in the `CHOOSE` place of the table if that reads better. Move U4b out
of "What comes next".

## Where, overrides
- Worktree: `$SCRATCH/w-u4b`, branch `u4b-translator` (from origin/TLA+ ca83ce5). Commit there.
  Do not push.
- Env: `source $SCRATCH/s3env.sh`. `USE_FORK` is the fork's `TLA+` a3138cc, already built. Do not
  change its sources. `use -nogui -nr` reads stdin, so close it.
- Keep each file's line endings, and write new files with LF.
- If a hook blocks a commit message in Bash, write it to a file and use `git commit -F`.
- If you stop at your budget, commit what passes and report what is left, step by step.

Report under 300 words: each step with its command and exit code, the measured pick note, and
every bug found and not fixed, one line each.

Budget: $5
