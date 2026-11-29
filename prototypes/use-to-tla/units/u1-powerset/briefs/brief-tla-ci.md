# Unit TLA-CI: a CI on the `TLA+` branch of use4llm-plugins that checks the TLA+ work

## Goal
The TLA+ work proves that a TLA+ spec at the full modeling power of TLA+ and PlusCal compiles
from a USE model, and that the translator is never wrong in silence. The owner's rule: the PRs
and the CI of the `TLA+` branch are oriented toward TLA+. Today `.github/workflows/ci.yml` and
`oracle.yml` run only for `develop` (ModelValidator gates), so a PR into `TLA+` runs nothing and
the prototype's checks run only on the lead's machine. Add a workflow that reruns the
prototype's own checks on GitHub for every push to `TLA+` and every PR into it.

## Where
- Worktree: $SCRATCH/w-ci
  (branch `tla-ci`, from `TLA+` of kapp667/use4llm-plugins). Commit there; do not push.
- Read: `prototypes/use-to-tla/analysis/phase-e/run-e2.sh` (how the scripts build the fork's USE
  home from a checkout of kapp667/use4llm and run tlaops and TLC), `run-e3.sh`, `phase-g/run-g1.sh`,
  `phase-s/run-s1.sh` to `run-s6.sh`, `run-u3a.sh`, `analysis/tla-inventory/probe.sh`,
  `coverage.py`, `probe_check.py`, and `ci/lead-gate.sh` (how it fetches the USE 7.5.0 release with
  a pinned sha256).
- Do not change `ci.yml`, `oracle.yml`, the translator, the scripts' verdicts, the protocol or
  the log. Do not touch the branch `claude/brave-gauss-m0bmj8`.

## The change
1. `prototypes/use-to-tla/ci/tla-ci.sh <out dir>`: one entry point that needs only env vars
   `USE_FORK` (a checkout of kapp667/use4llm at `TLA+`), `USE_RELEASE` (USE 7.5.0 home) and
   `TLA2TOOLS` (tla2tools.jar). It runs, in order, and exits non-zero on the first failure:
   `probe.sh`, `coverage.py`, `probe_check.py`, `run-s1.sh` to `run-s6.sh`, `run-u3a.sh`,
   `run-e3.sh`, `run-g1.sh`. One PASS or FAIL line per step, `ALL TLA CHECKS PASS` at the end.
2. `.github/workflows/tla.yml`: on `push` and `pull_request` to `TLA+`, and `workflow_dispatch`.
   Checks out this repo and kapp667/use4llm at ref `TLA+` (the fork; use `actions/checkout`
   with `repository:`; say in the report if a private fork would need a token), sets up the JDK
   the scripts need (see lead-gate.sh), caches `~/.m2`, fetches USE 7.5.0 with the sha256 of
   lead-gate.sh and tla2tools.jar at a pinned release with its sha256 (compute it from the jar
   you download, and compare it with the local one at
   $SCRATCH/interrogate/adv-3/dl/tla/tla2tools.jar
   to pick the same version), then runs `tla-ci.sh`. Pin each action by a full version tag.
3. Run `tla-ci.sh` locally from a fresh out dir with
   `USE_FORK=$SCRATCH/tla-use`
   `USE_RELEASE=$SCRATCH/interrogate/adv-3/dl/use/use-7.5.0`
   `TLA2TOOLS=<that jar>`, wrapped in
   `flock $SCRATCH/fork.lock`
   (other agents build the same fork). It must print ALL TLA CHECKS PASS. Then show it fails:
   rerun one step on a broken copy (for example a copy of the worktree with one judge expectation
   changed, in your scratch folder) and see FAIL and a non-zero exit.
4. Validate the YAML (python3 -I with yaml if available, or `actionlint` if installed).

## Done
One commit on `tla-ci`, message in idiomatic software-engineering English ending with only
`Co-Authored-By: Claude Sonnet 5.5 <noreply@anthropic.com>`. LF, no local paths in committed
files, no personal data, no `Claude-Session:` line or session link.

## Report
Each step with its command and exit code; the run time of `tla-ci.sh`; the pinned versions and
checksums; the commit hash and `git show --stat`; every bug found and not fixed, one line each.
