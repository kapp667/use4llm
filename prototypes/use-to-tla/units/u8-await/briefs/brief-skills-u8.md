# Verification skills for unit U8: the full SOIL `await` in USE

## Goal
The forks give an LLM formal verification in an agentic flow where the USE model, the code and
later model updates stay linked. USE must never report success wrongly: every answer is right,
or an explicit error. U8 widens the `await` slice: an `await` may now stand anywhere in one
operation body (an `if` branch, a `while` body, a nested block, labelled or not) and is a step
boundary there, as PlusCal with a label right before the await. `resume N` runs the body on from
just after the await, so an enclosing `while` re-tests its condition. An `await` in a `for` is a
compile error. `write` records each `resume N`, so a replay gives the same run. Your job is the
verification that goes with that change, as the upkeep loop of
`$SCRATCH/w-u2/.claude/skills/use-mode/SKILL.md`
asks (section "Upkeep loop"; read only that section).

## Inputs
- Worktree `<wt>` = `$SCRATCH/use-u8`,
  branch `feat-await-full` (origin/TLA+ plus the U8 tests and code). Build the jar once with
  `mvn -q -o package -DskipTests` if `use-gui/target/use-gui.jar` is older than the last commit.
  Commit there; do not push.
- The spec: `$SCRATCH/u8/evidence/spec-u8.md`,
  with its models and command files in `claims/` next to it. Do not open `hidden/` or `fix-1.diff`.
- The skills to maintain, both from the slice: `.claude/skills/verify-use/features/await.md` with
  its journey `journeys/await`, and `.claude/skills/verify-await` (its interpreter and scope).
  Both still describe the top-level rule.
- `ci/verification-sync.sh` and `ci/skill-checks.sh`: read their headers for the coverage record
  and the sync commit format.
- USE home: `$MV_CACHE/use/use-7.5.0`. The shell reads stdin after the command
  file: close stdin when you run it.

## Do
1. verify-use, pstack `maintain-verification-skill` on the await feature only: fix the feature
   file, and add one journey through the real shell: an await in an `if` branch that blocks with
   the statements before it kept, a `while` that blocks on each turn and ends, `write` listing the
   resumes, and an await in a `for` refused. Run the skill's `scripts/prove.sh <dir>` and see ALL
   PASS.
2. verify-await, pstack `maintain-formal-verification-skill`: widen the interpreter and the scope
   to bodies whose await sits in an `if` branch or a `while` body (for example a consumer
   `while k > 0 do await n > 0; n := n - 1; k := k - 1 end` with k in 1..2), keep the slice's
   schedules, and keep one USE run in as few batches as possible. Show the check failing on two
   broken variants of the production code built in a scratch copy, never committed: a resume
   that restarts the body instead of running on after the await, and a resume that leaves the
   enclosing `while` instead of re-testing its condition. Move the sync commit and update the
   covered files.
3. Any other formal skill that `ci/verification-sync.sh` reports STALE: rerun its check, and when
   the diff of its covered files leaves its model's steps unchanged, move its sync commit and
   write why in the skill.
4. Run `ci/skill-checks.sh` and `ci/verification-sync.sh`: pass and IN SYNC.
5. One commit, skills and tests only, no production code; keep each file's line endings. Message in
   idiomatic English ending with only `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>`.

Never edit production code in `<wt>`. If the shell does not do what the spec says, stop and report
it as a product bug with the transcript.

## Report
Each step with its command and exit code; the scope and number of cases; each broken variant and
the check's output on it; every bug found and not fixed, one line each. Under 300 words.

Budget: $2.5
