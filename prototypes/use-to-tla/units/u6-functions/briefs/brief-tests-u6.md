# Test writer: unit U6, a quantifier over a function set in USE (kapp667/use4llm)

Read first, in full, and follow it except where this file says otherwise:
`$PLUGINS/.claude/skills/use-mode/briefs/brief-tests-use.md`.
`$S` = `$SCRATCH`.

- Spec: `$S/u6/evidence/spec-u6.md` (sections 2 and 3 say what to test; never open
  `fix-1.diff`). Claim inputs and measured outputs: `$S/u6/evidence/claims/` (`out-try-*.txt`).
- Worktree: `$S/use-u6`, branch `u6-tests`, at fork `TLA+` 100ca91. Commit there; do not push.
- Evidence: `$S/u6/evidence`. Write the hidden checks in `$S/u6/evidence/hidden/run.sh <worktree>`,
  in the style of `$S/u7/evidence/hidden/run.sh` (which you may read): one check per claim of
  section 3 that no ShellIT pair covers, plus at least one that a plausible wrong implementation
  fails (for example an enumeration that misses one map, partial maps in the result, a bound
  that truncates in silence instead of the error of claim 12, a defined result when a set holds
  undefined). Capture stderr into stdout in order, drop lines with
  "Picked up JAVA_TOOL_OPTIONS", close stdin (`< /dev/null`). Show each failing on the base build.

What to commit, tests only:
- New ShellIT pairs, from the next free number after t253, covering the claims of section 3:
  the full result and its order, size, `exists` and `forAll` over it, the declared iterator
  type, the partial map that is not in it, the empty domain and empty range, the bound and the
  error past it, undefined elements, each refusal message, and `includes` of a Map attribute. Group claims so there are a few pairs, not one per claim.
- Copy every expected shell line from a `claims/out-try-*.txt` file with a script, never type it
  by hand. The lead runs your tests against the spec's tried diff before an implementer sees them.

Build and run under `$S/forklock <command>`; never nest it. ShellIT:
`mvn -B -pl use-core,use-gui verify -Dtest=NONE -Dsurefire.failIfNoSpecifiedTests=false -Dit.test=ShellIT -DfailIfNoTests=false`.
Show the new pairs failing on the base for the intended reason (a parse or type error today).

Report under 250 words: each step with its command and exit code, the commit, and every bug
found and not fixed, one line each.

Budget: $1.5
