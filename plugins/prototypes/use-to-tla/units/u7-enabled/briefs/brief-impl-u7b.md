# Implementer: unit U7b, a failing step in `oclIsEnabled()` (kapp667/use4llm)

Read first, in full, and follow it except where this file says otherwise:
`$PLUGINS/.claude/skills/use-mode/briefs/brief-impl-use.md`.
`$S` = `$SCRATCH`.

- Spec: `$S/u7b/evidence/spec-u7b.md`. Tried diff: `$S/u7b/evidence/fix-1.diff`. Apply it first
  with `git apply`; write your own change only where a test still fails.
- Worktree: `$S/use-u7b`, branch `u7b-tests`, whose last commit holds the tests. Commit the code
  on top. Do not push. Do not open `$S/u7b/evidence/hidden/`.
- Change production code only. Never edit, weaken, skip or delete a test. If a test looks wrong,
  stop and report why.
- Keep each file's line endings (`MSystem.java` and others may be CRLF; check with `file`).
- Build and run under `$S/forklock <command>`; never nest it. Checks:
  `mvn -B -q -pl use-core test` and
  `mvn -B -pl use-core,use-gui verify -Dtest=NONE -Dsurefire.failIfNoSpecifiedTests=false -Dit.test=ShellIT -DfailIfNoTests=false`.
  Both must pass.

Report under 150 words: each step with its command and exit code, the commit.

Budget: $0.8
