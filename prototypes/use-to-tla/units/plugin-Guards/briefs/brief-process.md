# Guard unit, lot G (process guards)

## Goal

The production TLA+ plugin is never wrong in silence. Its checks must stay true between units and between sessions: a hidden check of a closed unit keeps a public journey, every plugin verification skill's script runs in CI, a skill that falls behind its code fails CI, and nothing private is pushed. This lot adds those guards to the repository tooling. It touches no file under `TlaPlugin/`.

## Read first

- `.claude/skills/use-mode/SKILL.md` in full, with its rule table at the end, and `prototypes/use-to-tla/TLA-PROTOCOL.md`, sections "Branches" and "Push guard".
- `p2p/tla-plugin/evidence/owner-guards.txt`: the owner's approved items. You implement items 1, 2, 3, 4, 6 and 8. Item 5 is another lot's. Item 7 is done outside the repository.
- `.claude/skills/verify-prototype-to-production/scripts/check-run.py` and its tests, `.github/workflows/tla.yml`, `.claude/hooks/privacy-gate.sh`, `ci/leak.pattern`, `prototypes/use-to-tla/githooks/`, `prototypes/use-to-tla/ci/save-unit.py`.
- The four `verify-tla-plugin*` skills under `.claude/skills/`, and the saved unit records under `prototypes/use-to-tla/units/plugin-U1/`, `plugin-U2/` and `plugin-U3/`, each with its `hidden/` folder.

## Tasks

1. **Item 1.** `check-run.py` fails a `unit-close` row when a hidden check saved for that unit has no public journey in the unit's verification skill. Decide how a hidden check names its journey (for example a header line in the hidden script) and document it where the next lead reads it.
2. **Item 6.** Apply item 1 to U1, U2 and U3. Where a hidden check has no public journey, add the journey to the right `verify-tla-plugin*` skill, run it, and show it passes on `origin/TLA+`.
3. **Item 3.** Give each `verify-tla-plugin*` skill a `ci.sh` that runs its script layer with no agent. CI on each pull request to `TLA+` finds them by folder name and runs them, so a new skill needs no list. The formal steps check runs a subset on each pull request and its whole scope only when its covered files change. Measure the time of each on the runner.
4. **Item 4.** CI fails a plugin verification skill whose covered files changed after its sync commit. Reuse the shape of the fork's `ci/verification-sync.sh` if it fits; read it with `git show` from kapp667/use4llm, branch `TLA+`.
5. **Item 2.** A script that saves an open unit's spec and hidden checks on a separate `claude/` branch, through `save-unit.py`'s path scrubbing, from a temporary clone, so a new session can recover them. It never puts them on the unit's code branch. Add its use to the protocol's "Branches" section.
6. **Item 8.** The privacy check runs as a git `pre-push` hook too, beside the existing guard in `prototypes/use-to-tla/githooks/pre-push`, reading `ci/leak.pattern`.
7. **Rule table.** Add two rows to the rule table of `.claude/skills/use-mode/SKILL.md`, in the table's style:
   - "Every arena seat, runner and judge, runs on Opus at the effort the task needs; seats differ by an identity written for the task, so that the identities are orthogonal, never by model." Enforced by: nothing mechanical in the repository; the owner's local model configuration sets every arena seat to Opus.
   - "Never cut a decisive task, such as an architecture study, for budget; ask the owner for the amount instead. The TLA+ plugin is a quality-control tool and its development runs with rigor." Enforced by: nothing mechanical.
   Also add one sentence to use-mode's "One bug, three roles" or the arena-related text, wherever an arena is mentioned, stating the first rule. Pass every changed document through pstack `technical-writing` and `unslop`.

Prove each new check on a broken variant: a hidden check with no journey, a skill whose covered file changed, a planted leak. Each must fail with a message that names the file.

## Limits

- Work in `$HOME/w-gp`, branch `tmp/guards-process-1796813878`. Commit in small commits, one per task, each with a message that ends with `Co-Authored-By: Claude <model> <noreply@anthropic.com>` and nothing after it. Do not push.
- Keep each file's line endings. Run `ci/hygiene.sh` before each commit.
- Committed text is idiomatic English with no cost, no budget, no local path, no session link and no word about roles or this machine.
- If a hook refuses a call, read what it names and retry the same tool. Never route around a hook with another tool.

## Report

Each task with its commit, its command and exit code, and the broken variant that made it fail. The measured CI times. Every gap found and not fixed, one line each.
