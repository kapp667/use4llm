# Verification skills for unit U4a: `either` and `with` in USE

## Goal
The forks give an LLM formal verification in an agentic flow where the USE model, the code and
later model updates stay linked. USE must never report success wrongly: every answer is right,
or an explicit error. U4a adds the PlusCal statements `either S1 or S2 ... end` (written
`either S1 | S2 end`) and `with v in S do T end` to SOIL, inside a process step. The shell command
`step p n m ...` takes one choice number per `either` and `with` met in the step, in order. A
`with` numbers the elements of S in the order that `?S` prints. A step that needs a choice and
gets none prints the options and is undone. An empty range, or a false `await` in the chosen
branch, disables the step: an explicit error, and the step is undone. Your job is the
verification that goes with that change, as the upkeep loop of
`$PLUGINS/.claude/skills/use-mode/SKILL.md` asks (section "Upkeep loop"; read
only that section). Keep it small: extend the U9a skills, add no new skill.

## Inputs
- Worktree `<wt>` = `$SCRATCH/use-u4a`,
  branch `feat-either` (fork TLA+ e85ddb4 plus the U4a tests and code, head 0a8965c). The jar is
  built. Commit there; do not push.
- The spec: `$SCRATCH/u4a/evidence/spec-u4a.md`,
  with its claims and its PlusCal probe `probes/Choice.tla` (TLC: 7 distinct states with
  `Free = {1,2}`, 3 with `Free = {1}`, cfgs `Choice.cfg` and `ChoiceOne.cfg`). Do not open
  `hidden/` or `fix-1.diff`.
- The skills to extend: `.claude/skills/verify-use/features/process.md` and its journey, and the
  formal skill `.claude/skills/verify-process` (interpreter, scope, broken variants, sync commit).
- USE home: `$USE_RELEASE` and `TLA2TOOLS` from
  `$SCRATCH/s3env.sh`. Wrap Maven
  and jar runs in `flock $SCRATCH/fork.lock`. Close stdin.

## Do
1. verify-use: add an `either` and `with` section to `features/process.md` and one journey through
   the real shell. The journey covers a step with no choice, which lists the options and is
   undone. It covers a full step with choices, with the state after it. It covers an empty
   `with` range refused with its error, and a `with` over a set whose iteration order differs
   from its printed order, such as `Set{5,7,9}`, where choice 1 binds the first printed element.
   Run `scripts/prove.sh <dir>`: ALL PASS.
2. verify-process (pstack `maintain-formal-verification-skill`): add the Choice cases. Over every
   schedule and every choice of the Choice toy, the set of states USE reaches must equal the set
   TLC reaches on `Choice.tla`: 7 with `Free = {1,2}` and 3 with `Free = {1}`. Show the check
   failing on one broken variant of the production code. Build it in a scratch copy and never
   commit it. Examples: a `with` that always binds the first element, or an `either` that runs
   only its first branch. Move the sync commit and update the covered files.
3. Any other formal skill that `ci/verification-sync.sh` reports STALE: rerun its check. When its
   model's steps are unchanged, move its sync commit and write why.
4. Run `ci/skill-checks.sh "$USE_RELEASE"` and `ci/verification-sync.sh`. Expect ALL SKILL CHECKS
   PASS and IN SYNC. Before you commit, run `git status --ignored .claude/skills` and check that
   `.gitignore` ignores no file your skills need. The fork's `.gitignore` keeps only listed skills.
5. Make one commit, skills only, no production code and no test change. Keep each file's line
   endings. Write the message in idiomatic English, ending with only
   `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>`. If a hook blocks a commit message in
   Bash, write it to a scratch file and use `git commit -F`.

Never edit production code in `<wt>`. If the shell does not do what the spec says, stop and report
it as a product bug with the transcript.

## Report
Each step with its command and exit code; the scope and number of schedules; the broken variant
and the check's output on it; every bug found and not fixed, one line each. Under 300 words.

Budget: $2.5
