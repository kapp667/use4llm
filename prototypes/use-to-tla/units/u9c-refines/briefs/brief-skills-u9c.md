# Verification skills for unit U9c: the refinement map `refines atomic` in USE

## Goal
The forks give an LLM formal verification in an agentic flow where the USE model, the code and
later model updates stay linked. USE must never report success wrongly: every answer is right,
or an explicit error. U9c: a model-level clause `refines atomic` with `map C::a = <OCL>` lines declares that the
labelled reading of the model's processes refines their atomic reading. On every `step p`, USE
accepts the step only if the mapped state stays the same or equals what some process body gives
when run atomically from the mapped state before the step; otherwise it prints an explicit error
and undoes the step. A refinement onto another model, associations and pre/post on a process
operation are refused at compile time. Your job is the verification that goes with that change, as the
upkeep loop of `$PLUGINS/.claude/skills/use-mode/SKILL.md` asks (section
"Upkeep loop"; read only that section). Keep it small: extend the U9a skills, add no new skill.

## Inputs
- Worktree `<wt>` = `$SCRATCH/use-u9c`,
  branch `feat-refines` (fork TLA+ f8e9f7c plus the U9c tests 804114e and code 1b0926f). The jar
  is built. Commit there; do not push.
- The spec: `$SCRATCH/u9c/evidence/spec-u9c.md`,
  with its claims and TLA+ probes (`probes/LockedRight.tla` refines, `LockedWrong.tla` and
  `RaceRefines.tla` are rejected by TLC). Do
  not open `hidden/` or `fix-1.diff`.
- The skills to extend: `.claude/skills/verify-use/features/process.md` and its journey, and the
  formal skill `.claude/skills/verify-process` (interpreter, scope, broken variants, sync commit).
- USE home: `$USE_RELEASE` from
  `$SCRATCH/s3env.sh`. Close stdin.

## Do
1. verify-use: add a refinement section to `features/process.md` and one journey through the
   real shell: a right map that keeps every step, a wrong map that refuses a step with its error
   and leaves the state and `write` unchanged, and one compile refusal. Run `scripts/prove.sh <dir>`: ALL PASS.
2. verify-process (pstack `maintain-formal-verification-skill`): add the refinement cases. Over
   every schedule of the locked and race toys, the set of steps USE accepts under a map must equal
   the set TLC accepts for the same map: the right map on the locked toy accepts every step (TLC:
   `LockedRight` holds), the identity map refuses at the first acquire, and the race refuses the
   lost-update write (TLC: `LockedWrong`, `RaceRefines` violated). Show the check failing on one
   broken variant of the production code built in a scratch copy, never committed: a check that
   tries only the stepping process, or that skips the check. Move the sync commit and update the covered files.
3. Any other formal skill that `ci/verification-sync.sh` reports STALE: rerun its check, and when
   its model's steps are unchanged, move its sync commit and write why.
4. Run `ci/skill-checks.sh "$USE_RELEASE"` and `ci/verification-sync.sh`: ALL SKILL CHECKS PASS and
   IN SYNC. Before you commit, check with `git status --ignored .claude/skills` that no file your
   skills need is ignored by `.gitignore`; the fork's `.gitignore` keeps only listed skills.
5. One commit, skills and tests only, no production code; keep each file's line endings. Message in
   idiomatic English ending with only `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>`.

Never edit production code in `<wt>`. If the shell does not do what the spec says, stop and report
it as a product bug with the transcript.

## Report
Each step with its command and exit code; the scope and number of schedules; the broken variant
and the check's output on it; every bug found and not fixed, one line each. Under 300 words.

Budget: $2.5
