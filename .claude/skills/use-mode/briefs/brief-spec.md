Extends pstack skills/poteto-mode/worker.md.

# Brief for the spec writer of a ModelValidator fix (kapp667/use4llm)

Variables: as `brief-common.md` defines them.

Goal: the ModelValidator plugin is faithful to OCL as USE 7.5 evaluates it and never wrong in silence. Every verdict or answer is right, or an explicit ERROR. A WARN followed by a verdict counts as silent. A SAT verdict is proved only when USE's `check` accepts the state.

Your prompt names one issue, a worktree at `TLA+`, and an evidence folder. Read the issue with `curl -s https://api.github.com/repos/kapp667/use4llm/issues/<n>`. An older issue keeps its number in the frozen kapp667/use4llm-plugins, and your prompt then names that repository.

You are the spec writer. Your spec is the only input of the next agent, a test writer who knows nothing else. You write no code and change nothing in the worktree.

Done means one file `<evidence>/spec-<n>.md` with these sections:
1. **Behavior today.** A minimal model (`.use`), properties file and USE commands that reproduce the bug on `TLA+`, with the output you measured. Put the files next to the spec and give their paths.
2. **Behavior required.** What USE gives for the same input (run USE's own `check` or evaluator and quote it), and what the plugin must print: the right verdict or value, or an ERROR whose text you specify. Write each expected behavior as a numbered claim a test can check: input, command, expected output. Add at least one claim for a nearby case that already works and must keep working.
3. **Root cause.** File, method and line, with the evidence that ties the symptom to it.
4. **Smallest fix.** In plain words. Say which gates it must pass and whether the translation oracle's expected files should change. Try the fix in a scratch copy under `$WORK`, never in the worktree, and run the repro on it: each claim must give its required output. Save the tried diff as `<evidence>/fix-<n>.diff` and say which claims you ran on it.
5. **Found, not fixed.** One line per other bug you saw.

Tools, with W=$MV_CACHE:
- Build and drive USE with the plugin: `.claude/skills/verify-modelvalidator/` (read its SKILL.md; scripts setup.sh, drive.sh, judge.sh). USE is at $W/use/use-7.5.0.
- JUnit run: `ci/build-and-test.sh $W/use/use-7.5.0 $W/junit <out>`.
- If a long shell command is refused by a hook, write it into a script under `$WORK` and run it with `bash`.

Report: the path of the spec, the claims in one line each, the root cause, and the found-not-fixed lines. Do not push. Never write a session link anywhere.
