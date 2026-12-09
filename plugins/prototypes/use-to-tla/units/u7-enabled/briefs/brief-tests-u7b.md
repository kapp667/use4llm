# Test writer: unit U7b, a failing step in `oclIsEnabled()` (kapp667/use4llm)

Read first, in full, and follow it except where this file says otherwise:
`$PLUGINS/.claude/skills/use-mode/briefs/brief-tests-use.md`.
`$S` = `$SCRATCH`.

- Spec: `$S/u7b/evidence/spec-u7b.md` (read sections 2 and 4 only for what to test, never the
  tried diff). Its claim files are in `$S/u7b/evidence/claims/`.
- Worktree: `$S/use-u7b`, branch `u7b-tests`, at fork `TLA+` b2e2bc0. Commit there; do not push.
- Evidence: `$S/u7b/evidence`. Write the hidden checks in `$S/u7b/evidence/hidden/run.sh`.
  Start from a copy of `$S/u7/evidence/hidden/run.sh` (U7's hidden checks, which you may read)
  and add one check per claim of spec-u7b section 2 that a ShellIT pair does not already cover.
  Capture stderr into stdout in order, and drop lines with "Picked up JAVA_TOOL_OPTIONS". Show
  each new check failing on the base build.

What to commit, tests only:
- New ShellIT pairs (next free numbers after t247) for claims 1, 2, 4 and 6 of spec-u7b.
- The change to `t246`'s expected lines that spec-u7b section 2 "ShellIT pairs whose expectation
  changes" gives, and nothing else in t242 to t247.
- Copy every expected shell line from a file the spec measured (`claims/out-try-*.txt`), never
  type it by hand: twice a hand-typed line missed a summary line such as
  "checked 1 invariant, N failure(s)." The lead runs your tests against the spec's tried diff
  before an implementer sees them.

Build and run under `$S/forklock <command>`; never nest it. ShellIT:
`mvn -B -pl use-core,use-gui verify -Dtest=NONE -Dsurefire.failIfNoSpecifiedTests=false -Dit.test=ShellIT -DfailIfNoTests=false`.
Show the new and changed pairs failing on the base for the intended reason.

Report under 250 words: each step with its command and exit code, the commit, and every bug
found and not fixed, one line each.

Budget: $1.5
