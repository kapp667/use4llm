# Verification skills for unit U9b: PlusCal procedures called by USE processes

## Goal
The forks give an LLM formal verification in an agentic flow where the USE model, the code and
later model updates stay linked. USE must never report success wrongly: every answer is right,
or an explicit error. U9b: inside a process step, a call to an operation that holds a label is a
PlusCal procedure. Its labels, loops, gotos and awaits cut the process's steps, its parameters
and locals are a frame on the process's stack of calls, and the end of its body returns to the
caller, which runs on to its next label. Recursion, a result type and a procedure that does not
start with a label are refused. Your job is the verification that goes with that change, as the
upkeep loop of `$PLUGINS/.claude/skills/use-mode/SKILL.md` asks (section
"Upkeep loop"; read only that section). Keep it small: extend the U9a skills, add no new skill.

## Inputs
- Worktree `<wt>` = `$SCRATCH/use-u9b`,
  branch `feat-procedure` (fork TLA+ 207d08b plus the U9b tests faec869 and code 9ba7da7). The jar
  is built. Commit there; do not push.
- The spec: `$SCRATCH/u9b/evidence/spec-u9b.md`,
  with its claims and PlusCal probes (`probes/Proc.tla` 39 states, `ProcRace.tla` 19 states). Do
  not open `hidden/` or `fix-1.diff`.
- The skills to extend: `.claude/skills/verify-use/features/process.md` and its journey, and the
  formal skill `.claude/skills/verify-process` (interpreter, scope, broken variants, sync commit).
- USE home: `$USE_RELEASE` from
  `$SCRATCH/s3env.sh`. Close stdin.

## Do
1. verify-use: add a procedure section to `features/process.md` and one journey through the real
   shell: two processes that take a lock inside a procedure, one blocking at the await in it,
   and one refused procedure. Run `scripts/prove.sh <dir>`: ALL PASS.
2. verify-process (pstack `maintain-formal-verification-skill`): add the spec's `ProcRace.tla` and
   `Proc.tla` cases, so the set of states USE reaches by `step` over every schedule equals TLC's
   states, projected as the existing cases are. Show the check failing on one broken variant of
   the production code built in a scratch copy, never committed: a procedure whose labels do not
   end a step. Move the sync commit and update the covered files.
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
