# Unit E2: the environment, bounds and constants written in the USE model

## Goal
The USE to TLA+ prototype aims to show that a transformed USE model can carry all the
information a TLA+ spec needs, so the spec is generated from USE and never written by hand.
Today the translator's environment lives in a separate settings file that USE does not read
(see the header of `Settings.java`): pools, argument domains, steps, labelled calls, contract
traces, invariant timing, skips, bounds, symmetry, `refines atomic`. The coverage matrix
(`analysis/coverage.tsv`) scores notions 8 (environment) and 14 (constants, bounds, symmetry)
`no` on `written_in_use` for this reason. This unit moves every directive into the model as
`@tla(key="value")` annotations, so a model alone is enough.

## Where
- Worktree (branch `TLA+` of use4llm-plugins, push guard active):
  `$P = $SCRATCH/proto-report`
- Code: `$P/prototypes/use-to-tla/translator/plugin/src/org/tzi/use/plugin/tla/`
  (`Settings.java`, `TlaOpsCommand.java`; others only if needed). Another agent edits
  `Split.java` on another branch: do not change `Split.java`.
- Notes: `analysis/gaps.md` sections 8 and 14, `analysis/coverage.md`, `analysis/phase-e.md`
  (the E1 annotations: fair, property, leadsTo).
- Facts: USE annotations must be `key="value"` (`USEBase.gpart` 488-492). Classes, attributes,
  operations, associations and invariants take annotations; check whether the model itself
  does, and where USE keeps only one annotation per name on an element (`Annotatable` keeps a
  map keyed by name, so put several keys inside one `@tla(...)`).
- Prior runs: `analysis/phase-e/run-e1.sh` runs `run-d4b.sh`, which runs d4a, d3 and d2.
- Env: `USE_FORK=$SCRATCH/tla-use`
  `USE_RELEASE=$SCRATCH/interrogate/adv-3/dl/use/use-7.5.0`
  `TLA2TOOLS=$SCRATCH/interrogate/adv-3/dl/tla/tla2tools.jar`

Do not change the USE fork, `TLA-PROTOCOL.md`, the log, `analysis/coverage.*` or
`translator/scripts/results-diff.py`.

## Design constraints
- One annotation form per directive, placed on the element it is about (a pool and symmetry
  on the class, a bound on the attribute or the class, a step or `calls` on the operation, a
  skip on the invariant). Domains of a type with no element of its own: say where you put them
  and why. Write the full mapping table in `analysis/phase-e.md` (a new E2 section).
- The settings file becomes optional: `tlaops <model-only>` must work. When both exist, the
  translator merges them only if they agree, and refuses with a message on a conflict. Never a
  silent choice.
- A model with no `@tla` environment annotations and its settings file gives byte-identical
  output to before.
- USE's answers do not change: the fork loads each annotated model and `check` prints the same
  as for the model without annotations.

## Checks
`analysis/phase-e/run-e2.sh <out dir>`, from scratch, asserting each verdict:
1. For each existing probe pair (at least `birth-labelled`, `incby`, `bump`, `transfer`,
   `counter`, and civstat with its `symmetry` and `bound` if a civstat probe exists in the
   repository), an annotated copy of the model with no settings file gives `UseOps.tla`,
   `UseOps.cfg` (and `UseOpsAtomic.tla` where it applies) byte-identical to the settings
   version. Commit the annotated copies; generate nothing by hand in the spec.
2. A conflict between the file and an annotation is refused with a message.
3. The fork's USE gives the same `check` output with and without the annotations.
4. `run-e1.sh` still exits 0 with its numbers.

## Done
`run-e2.sh` exits 0. One commit on `TLA+` (do not push), message in idiomatic
software-engineering English ending with only
`Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>`. LF, no local paths.

## Report
The mapping table; each step with its command and exit code; the numbers of checks 1 to 4;
the commit hash and `git show --stat`; every bug found and not fixed, one line each.
