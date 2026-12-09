# Verification skills for unit U9a: PlusCal `process` in USE

## Goal
The forks give an LLM formal verification in an agentic flow where the USE model, the code and
later model updates stay linked. USE must never report success wrongly: every answer is right,
or an explicit error. U9a gives USE processes: `process run()` (or `fair process`,
`fair+ process`) on a class operation makes each instance a process with its own frame and
program counter, and the shell command `step p` runs one PlusCal step of `p`, label to label, a
false `await` stopping it. `write` records each `step p`, so a replay gives the same run. Your job
is the verification that goes with that change, as the upkeep loop of
`$PLUGINS/.claude/skills/use-mode/SKILL.md` asks (section "Upkeep loop"; read
only that section).

## Inputs
- Worktree `<wt>` = `$SCRATCH/use-u9a`,
  branch `feat-process` (origin/TLA+ plus the U9a tests 8005e3d and code 9e5f065). The jar is
  built. Commit there; do not push.
- The spec: `$SCRATCH/u9a/evidence/spec-u9a.md`,
  with its models, command files and PlusCal probes in `claims/` and `probes/` next to it. Do not
  open `hidden/` or `fix-1.diff`.
- Precedents: `.claude/skills/verify-use/features/await.md` with its journey, and the formal skill
  `.claude/skills/verify-await` (its interpreter, scope, broken variants and sync commit).
- `ci/verification-sync.sh` and `ci/skill-checks.sh`: read their headers for the coverage record
  and the sync commit format.
- USE home: `$USE_RELEASE` from
  `$SCRATCH/s3env.sh`. The shell
  reads stdin after the command file: close stdin when you run it.

## Do
1. verify-use, pstack `maintain-verification-skill`: add a feature file `process.md` and one
   journey through the real shell: two processes racing on a counter that reach the lost update,
   the same with a lock taken by `await` that never loses one, a done process refused, `step`
   listing every process, `write` listing the steps, and one compile error. Run the skill's
   `scripts/prove.sh <dir>` and see ALL PASS.
2. A formal skill `verify-process`, pstack `create-formal-verification-skill`: the promise is that
   the set of states USE reaches by `step` over every schedule of two processes equals the set of
   states TLC reaches on the spec's PlusCal probes (`Race.tla` 13 states, `Locked.tla` 17 states),
   projected onto the same variables. Enumerate every schedule up to the bound that covers every
   TLC state, in as few USE runs as possible. Show the check failing on two broken variants of the
   production code built in a scratch copy, never committed: a label that does not end a step,
   and a step that shares one frame between processes. Record its coverage and sync commit as
   `verify-await` does, and add it to `ci/skill-checks.sh`.
3. Any other formal skill that `ci/verification-sync.sh` reports STALE: rerun its check, and when
   the diff of its covered files leaves its model's steps unchanged, move its sync commit and
   write why in the skill.
4. Run `ci/skill-checks.sh` and `ci/verification-sync.sh`: pass and IN SYNC.
5. One commit, skills and tests only, no production code; keep each file's line endings. Message in
   idiomatic English ending with only `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>`.

Never edit production code in `<wt>`. If the shell does not do what the spec says, stop and report
it as a product bug with the transcript.

## Report
Each step with its command and exit code; the scope and number of schedules; each broken variant
and the check's output on it; every bug found and not fixed, one line each. Under 300 words.

Budget: $3
