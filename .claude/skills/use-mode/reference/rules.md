Extends pstack skills/correct/SKILL.md.

# Rules and what enforces them

pstack `correct`, section "Keep the rule table", keeps this table. A repeat follows Encode Lessons
in Structure at the highest level of `correct`, in the same change. The rules that nothing
enforces are in `SKILL.md`, section "Rules that nothing enforces".

| Rule | Enforced by |
| --- | --- |
| Nothing from experimental work goes into `develop`; its PRs target the experimental branch of kapp667/use4llm, never the frozen kapp667/use4llm-plugins | `prototypes/use-to-tla/githooks/pre-push` refuses pushes to `develop`, `main` and `master`. The project hook `.claude/hooks/tla-pr-target.py` refuses a `gh api` call that creates or retargets a PR to `develop`, except a "do not merge" showcase. It refuses the merge of a PR whose base, which it reads with `gh api`, is not `TLA+`, and any PR created, changed or merged in kapp667/use4llm-plugins. `.claude/hooks/test-tla-pr-target.sh` tests it |
| A fix the experimental work needs, a CI file included, lands on the experimental branch; never ask the owner to merge into `develop` | Nothing checks the request to the owner. The workflows in `.github/workflows/` run on each PR to `TLA+`, so no fix waits on `develop` |
| One agent never writes both the tests and the code of a change to USE | `ci/check-role-split.sh`, run by the `pre-push` guard and by CI on `TLA+`; proved on a set-aside commit that mixed them |
| An agent's commit keeps each file's line endings | The same script. `ci/hygiene.sh`, which CI runs on each PR, also fails a file with mixed line endings or switched between CRLF and LF |
| A verification skill stays true to the code it covers | `ci/verification-sync.sh` in CI on `TLA+` fails when a covered file changed after a skill's sync commit; `ci/skill-checks.sh` reruns every check on each push |
| A hidden check stays out of every implementer's checkout until its unit is merged | Nothing while the unit is open: the lead keeps it in the scratch folder. `save-unit.py` refuses a file that still holds a local path when the unit is saved |
| Experimental work starts from the experimental branch, which stays up to date with `develop` | `ci/tla-base-check.sh`, which the `pre-push` guard runs on a push to `TLA+`, refuses a unit merged from a branch cut from `develop` and a `TLA+` behind `develop` |
| No session link, local path or personal data in anything published | `ci/leak.pattern`, which three checks read: `.claude/hooks/privacy-gate.sh` on each `git push` and `gh api` call, `save-unit.py` when a unit is saved, and `ci/hygiene.sh` in CI on each PR |
| Run `decide.md` before you ask the owner anything, and ask only when it cannot answer; during the TLA+ work, the ModelValidator's code does not change and its one role is the one `TLA-PROTOCOL.md`, section "Branches", gives | `.claude/hooks/ask-only-allowed.py` refuses an `AskUserQuestion` whose header is not Budget, Deploy, Deletion, Force-push, Guard or Consent, or whose question has no line that starts with `Decide:`. `.claude/hooks/test-ask-only-allowed.sh` tests it. Nothing enforces the ModelValidator part |
| A test writer's expected shell output matches what the spec's tried diff prints | `prototypes/use-to-tla/ci/tests-on-tried-diff.sh`, run by the lead before the implementer starts; proved on U7's test commit, where it named the two hand-typed lines of t244 and t245 |
| Runs of the shared fork never wait on each other's lock | `prototypes/use-to-tla/ci/forklock`, which is reentrant and fails after 30 minutes instead of hanging |
| Each decision gets a log row with its class, and an owner reversal is recorded on that row | `prototypes/use-to-tla/ci/decision-rates.py`, the first step of `tla-ci.sh`, fails on a log line without 8 fields and when a class has two reversals among its last ten rows |
| A unit closes only when every item of "Close a unit" holds, the verification and formal verification skills included | `verify-prototype-to-production/scripts/check-run.py` fails a step 7 unit with no `unit-close` row whose evidence covers the items. Elsewhere nothing mechanical yet |
| Each unit of the TLA+ plugin closes with a verification skill and a formal verification skill | `check-run.py` refuses a `unit-close` row whose `verify` or `formal` item does not name an existing skill folder |
| Every agent starts with an explicit effort, the one `reference/roles.md` gives its role | `.claude/hooks/pstack-acts.py` refuses an `Agent` call with no `effort`. Nothing checks the value. `.claude/hooks/test-pstack-acts.sh` tests the hook in CI, and `ci/replay-pstack-acts.py` replays it on past transcripts |
| An agent reads the leaf that pstack's act table names before it writes a code, test or doc file | `pstack-acts.py` refuses the `Write`, `Edit` or `NotebookEdit` call until the agent's transcript has a full `Read` of that leaf, with no refusal cap. `test-pstack-acts.sh` checks that the hook's table matches pstack's when pstack is installed. Writes through `Bash` are not checked |
| An agent reads `principle-prove-it-works` before it finishes | `pstack-acts.py` blocks `Stop` and `SubagentStop`, and refuses `SubagentHandback`, until the agent's transcript has a full `Read` of that leaf. Agent types that are not pstack workers, listed in `NOT_WORKERS`, are exempt |
| An agent cites only the principles whose leaf it read | `pstack-acts.py` blocks the same finish when the final message names a principle of poteto-mode's Principles section whose leaf the agent's transcript has no `Read` of |
