# Unit E0: the TLA+ coverage matrix

## Goal
The USE to TLA+ prototype aims to show that a transformed USE model can carry all the
information a TLA+ spec needs, so the spec is generated from USE and never written by hand. The
transformed USE (the fork) is the reference; a hand-written TLA+ or PlusCal probe is the
independent judge. This unit builds the instrument that measures how far that goal is reached.

## Where
- Worktree: `$SCRATCH/cov`
  (branch `tla-coverage`, from `TLA+`). Commit there; do not push.
- Read: `prototypes/use-to-tla/analysis/gaps.md` (14 notions, ranked), `synthesis.md`,
  `notation.md`, `phase-b.md`, `phase-d.md`, the probes in `analysis/phase-b/`,
  `analysis/phase-d/`, `translator/probes/`, `translator/action-probes/`, and
  `translator/results/` (the committed outputs of the earlier prototype).
- Do not change the translator code, `TLA-PROTOCOL.md`, `tla-protocol-log.tsv`, or anything
  under `analysis/phase-d/` (another agent works there). Do not run TLC or USE: this unit reads
  committed evidence only.

## What to write
1. `prototypes/use-to-tla/analysis/coverage.tsv`, one row per notion of `gaps.md` (14 rows),
   columns:
   `notion` `written_in_use` `generated_in_tla` `checked_by_tlc` `judged_by_independent_probe`
   `evidence` `missing`.
   Each of the four status columns is `yes`, `partial` or `no`. `yes` needs a committed file
   that shows it (a probe, a run script with its printed numbers in a .md, a results file);
   put its repository-relative path in `evidence`. `partial` says in `missing` what is not
   covered. When the only evidence is prose with no committed run, the status is `no`.
   Count the D4a unit (commit 2caec36: `@tla(at="quiescent")`) for notion 12. Leave notion 13
   (refinement) at `no` with `missing` = "unit D4b in progress": the lead updates it.
2. `prototypes/use-to-tla/analysis/coverage.py`: a short script (`python3 -I coverage.py`)
   that reads coverage.tsv, checks that every `evidence` path exists in the repository, that
   every `yes` has evidence, and prints one line per notion plus a total: for each column the
   count of yes / partial / no, and a score (yes = 1, partial = 0.5) out of 56. Exit 1 if a
   check fails.
3. `prototypes/use-to-tla/analysis/coverage.md`: a short note (under 60 lines) in idiomatic
   software-engineering English: how to read the matrix, the score, and the three cheapest
   notions to close next, each with what it needs (annotation read by the translator, or a
   change to USE's grammar or evaluator) and the check that would prove it. Rank by value to
   the goal per cost, using gaps.md's cost classes.

Be strict: a notion that the translator handles but that no committed run shows is `partial`
at best. No local paths, session links or personal data in committed files.

## Done
`python3 -I prototypes/use-to-tla/analysis/coverage.py` exits 0. One commit, message in
idiomatic software-engineering English ending with only
`Co-Authored-By: Claude Sonnet 5.5 <noreply@anthropic.com>`.

## Report
The printed output of coverage.py, the three next notions, the commit hash and
`git show --stat`, and any evidence you found contradicting gaps.md, one line each.
