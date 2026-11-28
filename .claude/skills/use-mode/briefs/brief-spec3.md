Budget: $2.5

Variables: `$MV_CACHE` is the cache folder of `ci/lead-gate.sh` (default `$HOME/.cache/use4llm-gate`; it holds `use/use-7.5.0` (the USE 7.5.0 release), `junit` and `use-tests`). `$WORK` is your scratch folder outside the worktree. `<worktree>` is the git worktree the prompt names. `<evidence>` is the evidence folder the prompt names.

Goal: the ModelValidator plugin is faithful to OCL as USE 7.5 evaluates it and never wrong in silence. The plugin uses USE's own `check` as its oracle, so `check` itself must never report success wrongly. Every answer is right, or an explicit error.

You are the spec writer for two bugs in USE itself, repo kapp667/use4llm (a fork of USE 7.5). Read both issues with `gh` is NOT available; their text is below.

#10: `check Order::NotEmptyWhenPaid` checks 0 invariants and answers `0 failures`, with no message. `check NotEmptyWhenPaid` is refused, and then USE checks all invariants. Suspected place: argument parsing of `check` in `Shell.java`, around lines 364 to 402. Expected: a name that matches no invariant is an error, not a success on zero invariants.

#11: the summary line `checked N invariants, M failures` leaves out multiplicity violations. A state that violates a multiplicity shows `0 failures`, and the violation appears only on a separate line. Suspected place: `MSystemState.java`, summary around lines 1678 to 1680, the `Multiplicity constraint violation` message around line 1884.

Worktree: <worktree> (branch wip-spec3, from origin/develop). A built USE 7.5.0 is at $MV_CACHE/use/use-7.5.0 (bin/use -nogui). The repo builds with Maven (`mvn -q -pl use-core -am test` or see `.github/workflows/maven.yml`); find the fastest command that builds and runs use-core tests, and give it.

Do:
1. Reproduce each bug on the real tool with a tiny model and a .cmd/.soil script. Show the exact USE output.
2. Find the root cause (file, method, line).
3. Decide the required behavior so the change stays small and keeps USE's normal output for normal cases. For #11, decide between counting multiplicity violations in M, or adding them to the summary line in a way scripts can parse; keep the existing `checked N invariants, M failures` prefix parseable. The plugin repo parses this output in `ci/oracle/run.sh` of use4llm-plugins and state.sh (read only, do not change); say whether your choice breaks them. For #10, say how a qualified name `Class::inv` must resolve, and what error text an unknown name gives, with the check then NOT run on all invariants.
4. Write <evidence>/spec-10.md and spec-11.md, each with five sections: Behavior today (with USE output), Behavior required as numbered claims (input and expected output each, checkable by a test), Root cause, Smallest fix in plain words, Found not fixed. Also name in each spec where use-core tests live and an existing test class that drives the shell or MSystemState.check, which the test writer can copy.

Write no production code and no tests. Do not commit. Never write a session link anywhere. No local paths in what would be committed (specs are scratch, so paths there are fine).

Report: the two spec paths, the build/test command with its runtime, and any other bug found, one line each.
