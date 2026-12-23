Plugin test writer: put new tests in a class of their own, not in VerdictFileTest, VerdictClaims or VerdictGeneratedAndUsageTest (split by claude/test-timeouts-1798027300, commit 7436ed7d, issue 324). Do not depend on VerdictFileTest's helpers: they move to VerdictClaims. If the spec changes a text or status that an existing G, K or C test asserts, tell the main session which one.
CI guide (plugins/docs/tla-plugin-in-ci, lines at d5bf9263), edited in this unit's PR by a docs agent after the implementation:
- Misspelled annotation: check-a-model-in-ci.md:51, and a NEW case in guide_test.py (test writer).
- Relative -tlc: :65, and the comment on `jar=` in example/check-model.sh.
- Usage error under -q: :188, and the second run without -q in example/check-model.sh.
- Constants and assume: :179 and :189.
- The example script must keep working with the older pinned commit: keep the absolute jar path in check-model.sh and in the guide's commands (texts-PS.diff made the guide's command relative: undo that), keep the second run without -q.
- A sentence that is true only after the pin moves must not mislead a reader of the old pin. A later PR of the guide moves the pin only.
