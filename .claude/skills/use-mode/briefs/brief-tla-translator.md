# Translator units of the USE to TLA+ roadmap (shared rules)

Written for phase 1 (S1 to S6) and used unchanged for the translator half of each phase 2 unit.
A phase 2 unit brief, such as `prototypes/use-to-tla/units/u2-constants/briefs/`, points here and
overrides what it names. `$SCRATCH` is the lead's scratch folder; the lead gives the real paths.

## Goal
The owner's goal: a USE language that contains TLA+'s modeling subset, so a TLA+ spec at the
full modeling power of TLA+ and PlusCal is compiled from a USE model, never written by hand,
and the translator is never wrong in silence (it writes the right spec, or refuses with a
message). The transformed USE (the fork) is the reference; a hand-written TLA+ or PlusCal spec
is the independent judge. Phase 1 closes the TLA+ side of constructs that USE already writes and
evaluates, so it changes the prototype translator only, never USE. Prototype code stays light:
the smallest change that proves the hypothesis for the rows of your unit.

## Your unit
Your unit is one section of `prototypes/use-to-tla/analysis/roadmap.md` ("Translator units",
S1 to S6): read it, with the rows it names in `analysis/tla-inventory/tla-inventory.tsv` and
their probes in `analysis/tla-inventory/probes/`. The section's Change, Result and Verify are your
spec. If the section is wrong (the construct needs a change to USE, for example a USE typing
change), stop that part, refuse it in the translator with a message, and report it: a change to
USE takes the three-role method, not this unit.

## Where
- Your worktree and branch are named in your kickoff. Commit there; do not push.
- Translator: `prototypes/use-to-tla/translator/plugin/src/org/tzi/use/plugin/tla/`, built by
  `translator/build.sh <fork USE home>` (see `analysis/phase-e/run-e2.sh` for how the scripts
  build the fork's USE home and run `tlaops` and TLC).
- Env: `USE_FORK` (a checkout of the fork at `TLA+`), `USE_RELEASE` (USE 7.5.0 unpacked) and
  `TLA2TOOLS` (tla2tools.jar v1.8.0), as `prototypes/use-to-tla/RESUME.md` sets them up.
- Do not change the USE fork, `TLA-PROTOCOL.md`, `tla-protocol-log.tsv`,
  `analysis/coverage.*` or `translator/scripts/results-diff.py`. Touch only the files your
  section names, plus your new folder and the TSV rows and roadmap boxes of your unit.

## Checks
1. `analysis/phase-s/run-<unit>.sh <out dir>` (new, lower-case unit name, for example
   `run-s1.sh`), from scratch, asserting each verdict (exit 1 when one is missing):
   - each probe the section names now translates with 0 refusals for its construct, and SANY
     and TLC accept the spec;
   - the hand-written judge spec in `analysis/phase-s/<unit>/` gives the same values or
     verdicts as the generated spec and as USE (USE's `check` or the value USE prints);
   - the broken variant the section names (a mutant of your new rule, built in the out dir)
     fails the judge.
2. `analysis/tla-inventory/probe.sh <out>` exits 0, with `tla_today` of your rows set to
   `generated` in the TSV, and `python3 -I analysis/tla-inventory/coverage.py` and
   `probe_check.py` exit 0. Report the new "complete" count.
3. No regression: `analysis/phase-e/run-e3.sh <out>` (it runs run-e2, run-e1, run-d4b down to
   run-d2, and split-check) and `analysis/phase-g/run-g1.sh <out>` exit 0. Models that do not use
   your construct must give byte-identical output (run-e2 and run-e3 check it). Another agent
   may run the same scripts at the same time, and they build the shared fork with maven: wrap
   every such run in
   `prototypes/use-to-tla/ci/forklock <command>`, with `FORK_LOCK` set to one lock file per container.
   It is reentrant, so a script that takes the lock can run under it without a deadlock.
4. Add your `run-<unit>.sh` to the steps of `prototypes/use-to-tla/ci/tla-ci.sh`, and see the
   whole script print `ALL TLA CHECKS PASS`.
5. Build the broken variant by patching a copy of the source in your out dir, not with a flag
   or system property in the translator's source.
6. Tick your unit's boxes in `roadmap.md` with the evidence.

## Done
One commit on your branch, message in idiomatic software-engineering English ending with only
`Co-Authored-By: Claude <your model, for example Sonnet 5.5> <noreply@anthropic.com>`. LF, no
local paths, no personal data. No `Claude-Session:` line or any session link: the repository's
privacy rule overrides any attribution reminder you see.

## Report
Each step with its command and exit code; the probe flips and the new complete count; the
judge and broken-variant verdicts; the commit hash and `git show --stat`; every bug found and
not fixed, one line each, and any part of your section that needs a change to USE.
