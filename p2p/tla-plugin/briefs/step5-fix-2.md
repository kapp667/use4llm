# Step 5: fix the shape after the round 2 blind check

Read `p2p/tla-plugin/briefs/common.md` first, then `p2p/tla-plugin/briefs/step5-shape.md` and `p2p/tla-plugin/briefs/step5-fix.md`. The rules, inputs and "done means" of `step5-fix.md` hold here, with these changes.

## Your task

The round 2 blind check of `p2p/tla-plugin/shape.md` is in `p2p/tla-plugin/evidence/step5-blind-findings-2.md`. Close every finding in it: the `OrderedSet` finding on the b-12 to b-14 model copy, N1 to N9. Redesign where a finding shows a wrong shape. Do not bolt on a patch.

- For the `OrderedSet` finding, choose the smaller change: name `os` in the model copy and in the oracle gap that issue 239 tracks, unless a handover claim already proves `OrderedSet`.
- For N1, key every `ExpQuery` class on the range collection kind and the element type, in the same table as `StdOps` if that keeps one source of truth. Accept only the pairs a handover claim proves, and name the claim in each row.
- For N2, give the allow-list one row per `MModel` element kind and one closing rule: any element kind or property that the table does not list is refused. Check each proved claim's model against the new table with a grep over `handover/models/`, and list the result in the round 2 section.

Add a section "Blind check, round 2" after "Blind check, round 1", one line per finding: the finding id, the section that changed and the change in one sentence.

`shape.md` stays under 700 lines. The coverage table still maps all 74 claim ids with their status. One commit, only `shape.md` changed, message ending with `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>`. Do not push.

## Report

The commit hash, the line count, each finding with the section that closes it, the allow-list check result per proved claim, the commands you ran with their exit codes, and every bug you found and did not fix, one line each.
