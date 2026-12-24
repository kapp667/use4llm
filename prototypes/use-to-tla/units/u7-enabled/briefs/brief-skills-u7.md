# Verification skills for unit U7: `oclIsEnabled()` in USE

## Goal
The forks give an LLM formal verification in an agentic flow, where the USE model, the code and
later model updates stay linked. USE must never report success wrongly: every answer is right,
or an explicit error. U7 adds `p.oclIsEnabled() : Boolean` for a process object `p`. It is TLA+'s
`ENABLED` of p's step: true when some list of choices runs one step of `p` with no failure and
no block. Evaluating it leaves the state, `step` and `write` unchanged. While an operation call
or a process step is open, it is an explicit error, and so is a failure other than "disabled".
Your job is the verification that goes with that change, as the upkeep loop of
`$PLUGINS/.claude/skills/use-mode/SKILL.md` asks. Read only its section
"Upkeep loop". Keep it small: extend the existing skills, and add no new skill.

## Inputs
- The worktree `<wt>` is `$SCRATCH/use-u7`,
  branch `feat-enabled`: fork TLA+ a3138cc plus the U7 tests and code, head 6a05336. The jar is
  built. Commit there, and do not push.
- The spec is `$SCRATCH/u7/evidence/spec-u7.md`.
  Its TLA+ probe is `probes/Lock.tla`: TLC finds 9 states and gives `ENABLED` per process in each.
  Do not open `hidden/` or `fix-1.diff`.
- The skills to extend are `.claude/skills/verify-use/features/process.md` with its journeys, and
  the formal skill `.claude/skills/verify-process`, with its interpreter, scope, broken variants
  and sync commit.
- `$USE_RELEASE` and `TLA2TOOLS` come from
  `$SCRATCH/s3env.sh`. Wrap Maven
  and jar runs in `flock $SCRATCH/fork.lock`.
  Close stdin.

## Do
1. **verify-use.** Add an `oclIsEnabled` section to `features/process.md` and one journey through
   the real shell. Build its expected output from a real transcript, never by hand. The journey
   covers a process that is enabled, one blocked on an `await`, a done process, and one refusal
   while a call is open. Run `scripts/prove.sh <dir>` and expect ALL PASS.
2. **verify-process**, following pstack `maintain-formal-verification-skill`.
   - Add the `ENABLED` cases. Over every reachable state of the Lock toy, `oclIsEnabled()` for
     each process must equal TLC's `ENABLED` on `Lock.tla`.
   - Show the check failing on one broken variant of the production code. Build it in a scratch
     copy and never commit it. An example is an `oclIsEnabled` that reads only the `await` at the
     head of the label, or one that ignores `with` and `either` choices.
   - Move the sync commit, and update the covered files.
3. **Stale skills.** For any other formal skill that `ci/verification-sync.sh` reports STALE,
   rerun its check. When its model's steps are unchanged, move its sync commit and write why.
4. **CI scripts.** Run `ci/skill-checks.sh "$USE_RELEASE"` and `ci/verification-sync.sh`. Expect
   ALL SKILL CHECKS PASS and IN SYNC. Run `git status --ignored .claude/skills` and check that no
   file your skills need is ignored.
5. **Commit.** Make one commit, with skills only: no production code and no test change. Keep each
   file's line endings. End the message with only
   `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>`. If a hook blocks the message in
   Bash, write it to a file and use `git commit -F`.

Never edit production code in `<wt>`. If the shell does not do what the spec says, stop. Report it
as a product bug, with the transcript.

## Report
Under 300 words:
- each step, with its command and exit code;
- the scope;
- the broken variant, and the check's output on it;
- every bug found and not fixed, one line each.

Budget: $2.5
