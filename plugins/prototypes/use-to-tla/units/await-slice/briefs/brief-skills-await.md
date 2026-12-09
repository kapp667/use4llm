# Verification skills for the minimal `await` slice in USE

## Goal
The forks give an LLM formal verification in an agentic flow where the USE model, the code and
later model updates stay linked. USE must never report success wrongly: every answer is right,
or an explicit error. USE now has a minimal `await cond` statement: a top-level statement of an
operation body that blocks the call when `cond` is false, and the shell command `resume N` that
continues blocked call N only when `cond` holds. Your job is the verification that goes with that
change, as the upkeep loop of
`$SCRATCH/w-u2/.claude/skills/use-mode/SKILL.md`
asks (section "Upkeep loop"; read only that section).

## Inputs
- Worktree `<wt>` = `$SCRATCH/use-await`,
  branch `feat-await-slice` (origin/TLA+ plus the await tests and code). Build the jar once with
  `mvn -q -o package -DskipTests` if `use-gui/target/use-gui.jar` is older than the last commit.
  Commit there; do not push.
- The spec: `$SCRATCH/await/evidence/spec-await.md`,
  with its models and command files in `claims/` next to it. Do not open `hidden/` or `fix-1.diff`.
- Template: the goto skills commit `d65160a` in `<wt>` (verify-use feature file and journey, and
  the formal skill `.claude/skills/verify-goto`). Copy its shape.
- `ci/verification-sync.sh` and `ci/skill-checks.sh`: read their headers for the coverage record
  and the sync commit format.
- USE home: `$MV_CACHE/use/use-7.5.0`. The shell reads stdin after the command
  file: close stdin when you run it.

## Do
1. verify-use: a feature file for `await` and `resume`, and one journey through the real shell:
   a call that blocks, `resume` listing it, `resume N` refused while the condition is false, a
   second call that makes it true, `resume N` finishing the call, `undo` refused while a call is
   blocked, and `await` outside an operation body refused. Run the skill's `scripts/prove.sh <dir>`
   and see ALL PASS.
2. A new formal skill `.claude/skills/verify-await`. Promise: for every schedule in the scope, the
   state USE prints after each command, and whether each command blocks, is refused or finishes,
   equal those of a small Python interpreter of the spec's semantics. Scope, for example: one
   counter `n` in 0..2, two or three calls drawn from a producer (`n := n + 1`) and consumers
   (`await n > 0; n := n - 1; got := got + 1`), and every schedule of start and `resume N`
   commands up to a stated length. Run the jar in as few batches as possible. Show the check
   failing on two broken variants of the production code built in a scratch copy, never committed:
   an `await` that never blocks, and a `resume` that runs the call even when the condition is
   false. Record the sync commit and the covered files.
3. Run `ci/skill-checks.sh` and `ci/verification-sync.sh`: pass and IN SYNC.
4. One commit, skills and tests only, no production code; keep each file's line endings. Message in
   idiomatic English ending with only `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>`.

Never edit production code in `<wt>`. If the shell does not do what the spec says, stop and report
it as a product bug with the transcript.

## Report
Each step with its command and exit code; the scope and number of cases; each broken variant and
the check's output on it; every bug found and not fixed, one line each. Under 300 words.

Budget: $2.5
