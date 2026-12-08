# Implementer: unit U5, a `Map` type and literal (kapp667/use4llm)

Read first, in full, and follow it except where this file says otherwise:
`$PLUGINS/.claude/skills/use-mode/briefs/brief-impl-use.md`.
`$S` = `$SCRATCH`.

- Spec: `$S/u5/evidence/spec-u5.md`. Tried diff: `$S/u5/evidence/fix-1.diff`. Apply it first
  with `git apply`; write your own change only where a test still fails.
- Worktree: `$S/use-u5`, branch `u5-tests`, whose last commit holds the tests. Commit the code
  on top. Do not push. Do not open `$S/u5/evidence/hidden/`.
- Change production code only. Never edit, weaken, skip or delete a test. If a test looks wrong,
  stop and report why.
- Keep each file's line endings (check each touched file with `file`; new files use LF).
- Build and run under `$S/forklock <command>`; never nest it. Checks:
  `mvn -B -q -pl use-core test` and
  `mvn -B -pl use-core,use-gui verify -Dtest=NONE -Dsurefire.failIfNoSpecifiedTests=false -Dit.test=ShellIT -DfailIfNoTests=false`.
  Both must pass.

Report under 150 words: each step with its command and exit code, the commit.

Budget: $1
