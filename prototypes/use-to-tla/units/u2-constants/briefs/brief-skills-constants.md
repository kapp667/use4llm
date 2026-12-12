# Verification skills for U2: model constants and `assume` in USE

## Goal
The forks give an LLM formal verification in an agentic flow where the USE model, the code and
later model updates stay linked. USE must never report success wrongly: every answer is right,
or an explicit error. USE now has model constants and assumptions (unit U2 of the TLA+ roadmap).
Your job is the verification that goes with that change to USE, as the repo's upkeep loop asks
(`$PLUGINS/.claude/skills/use-mode/SKILL.md`, section "Upkeep loop"; read it).

## Inputs
- Worktree `<wt>` = `$SCRATCH/w-u2s`,
  branch `u2-skills`, at the fork's `TLA+` with U2 merged. Its built jar is under
  `use-gui/target` (build with `mvn -q -o package -DskipTests` if missing). Commit there; do not push.
- The spec, with the exact syntax, semantics and messages:
  `$SCRATCH/u2/evidence/spec-constants.md`.
  In short: `constants N : Integer, K : Set(Integer)` and `assume Name: expr` at the model's top
  level; the shell command `constants N = 3, K = Set{1,2}` gives all values at once; other
  commands are refused until it ran; a false assume is refused by name; an assignment to a
  constant is a compile error `Model constant `N' cannot be assigned.`; values hold until `reset`.
- Templates to copy, from the previous change to USE (commit a5f3ab0 in `<wt>`): the feature file
  and journey added to `.claude/skills/verify-use`, and the skill `.claude/skills/verify-powerset`.
- `ci/verification-sync.sh` and `ci/skill-checks.sh` in `<wt>`: read their headers. A new skill
  needs the coverage record and sync commit format they read.

## Do
1. verify-use: add a feature file for constants and assume, and one journey that drives the real
   shell: declare, give values, query `?N` and `?K`, assignment refused with N unchanged, a false
   assume refused by its name, a command refused before `constants`, `reset` then new values, and
   a model without constants unchanged. Run the skill's `scripts/prove.sh <evidence dir>` and see
   ALL PASS.
2. A new formal skill `.claude/skills/verify-constants`: over a stated scope (for example
   N in -3..4 and K every subset of {0..3}, with two or three assumes that mix N and K), run the
   real jar in as few batches as possible and compare with Python: the `constants` command is
   accepted exactly when every assume holds; when refused, the message names the first false
   assume; when accepted, `?N` and `?K` print the given values. Show it failing on two broken
   variants of the production code, each built in a scratch copy, never committed: one that skips
   the assume check, one that keeps the old value after `reset`, or another that breaks the
   promise if that one cannot be built. Record the sync commit and the covered files.
3. Run `ci/skill-checks.sh` and `ci/verification-sync.sh` and see them pass and IN SYNC.
4. Commit the skills in one commit (tests and skills only, no production code; keep CRLF files
   CRLF). Message in idiomatic English, ending with only
   `Co-Authored-By: Claude <your model> <noreply@anthropic.com>`.

Never edit production code in `<wt>`. If the real shell does not do what the spec says, stop and
report it as a product bug with the transcript; do not write the docs around it.

## Report
Each step with its command and exit code; the scope and the number of cases; each broken variant
and the check's output on it; every bug found and not fixed, one line each. Under 300 words.

Budget: $1.2
