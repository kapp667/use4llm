# Brief for the spec writer of a fix in USE itself (kapp667/use4llm, a fork of USE 7.5)

Variables: `$MV_CACHE` is the cache folder of `ci/lead-gate.sh` (default `$HOME/.cache/use4llm-gate`; it holds `use/use-7.5.0` (the USE 7.5.0 release), `junit` and `use-tests`). `$WORK` is your scratch folder outside the worktree. `<worktree>` is the git worktree the prompt names. `<evidence>` is the evidence folder the prompt names.

Goal: the ModelValidator plugin is faithful to OCL as USE 7.5 evaluates it and never wrong in silence. The plugin and its scripts trust USE's own answers (`check`, the evaluator, exit codes), so USE must never report success or a value wrongly. Every answer is right, or an explicit error.

Your prompt names one issue, a worktree at develop, and an evidence folder. Read the issue with `curl -s https://api.github.com/repos/kapp667/use4llm/issues/<n>`.

You are the spec writer. Your spec is the only input of the next agent, a test writer who knows nothing else. You write no code and change nothing in the worktree.

Build and run, from the worktree:
- `mvn -q -B -o -pl use-core,use-gui -am package -DskipTests` builds `use-gui/target/use-gui.jar` (drop `-o` if offline fails).
- Run USE with `java -jar use-gui/target/use-gui.jar -H=<home> -nogui -nr model.use script.cmd` (`bin/use` has CRLF endings and fails). A home with `etc/` is the USE 7.5.0 release at $MV_CACHE/use/use-7.5.0.
- use-core unit tests: `mvn -q -B -o -pl use-core test`. Shell end-to-end tests: `mvn -B -pl use-core,use-gui verify -Dtest=NONE -Dsurefire.failIfNoSpecifiedTests=false -Dit.test=ShellIT -DfailIfNoTests=false` (needs network), with pairs `use-gui/src/it/resources/**/testfiles/shell/tNNN.use` + `tNNN.in`.

Done means one file `<evidence>/spec-<n>.md` with these sections:
1. **Behavior today.** A minimal model and script that reproduce the bug on develop, with the output you measured. Files next to the spec.
2. **Behavior required.** Numbered claims a test can check: input, command, expected output (text or exit code). Add at least one claim for a nearby case that already works and must keep working.
3. **Root cause.** File, method and line, with the evidence.
4. **Smallest fix.** In plain words, no code. Name the existing test class or ShellIT pair the test writer should copy.
5. **Found, not fixed.** One line per other bug you saw.

If a long shell command is refused by a hook, write it into a script in your evidence folder and run it with `bash`. Do not commit, do not push, never write a session link anywhere.

Report, at most 150 words: the spec path, the claims in one line each, the root cause, the found-not-fixed lines.
