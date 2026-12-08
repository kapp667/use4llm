# Step 5: fix the shape after the blind check

Read `p2p/tla-plugin/briefs/common.md` first, then `p2p/tla-plugin/briefs/step5-shape.md`, the brief the shape must meet.

## Your task

A blind check of `p2p/tla-plugin/shape.md` found 5 blocking and 17 minor findings. They are in `p2p/tla-plugin/evidence/step5-blind-findings.md`. Change `shape.md` so that each finding listed below is closed. Redesign where a finding shows a wrong shape, per the principle skill `redesign-from-first-principles`. Do not bolt on a patch. Read these pstack skills in full first: `architect`, and the principle skills `boundary-discipline`, `type-system-discipline`, `model-the-domain`, `minimize-reader-load` and `laziness-protocol`.

Close these findings:

- every blocking finding, B1 to B5;
- the minor findings that could give a wrong result with no error, or a check too weak to fail: M1, M2, M5, M8, M9, M10, M11, M12, M15 and M17.

Leave M3, M4, M6, M7, M13, M14 and M16 as they are. The lead tracks them in an issue, and the step 6 plan settles M4 and M6.

For B2, refuse each listed model feature by name, through an allow-list of the model features the handover proves. For M9, refuse a `for` loop and a nested block unless a handover claim proves them. Do not add constructs that no claim proves.

## Inputs

- `p2p/tla-plugin/shape.md` and `p2p/tla-plugin/evidence/step5-blind-findings.md`
- `p2p/tla-plugin/handover/`, to check claims against
- the USE source in the read-only checkout your kickoff names

Do not open the lead's scratch folder, any earlier candidate design or any judge report. Do not open `prototypes/use-to-tla/translator/` in any checkout, nor `ModelValidator/`.

## Done means

- Each closed finding has a change you can point to, and a new line in a section "Blind check, round 1" at the end of `shape.md`. Each line gives the finding id, the section that changed and the change in one sentence.
- The coverage table still maps all 74 claim ids. Rerun your id check.
- `shape.md` stays under 650 lines, is written per pstack `technical-writing` and `unslop`, and keeps LF line endings.
- One commit on the current branch of the worktree your kickoff names, with only `shape.md` changed. Its message ends with `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>`. Do not push.

## Report

The commit hash, the line count, each finding with the section that closes it, the commands you ran with their exit codes, and every bug you found and did not fix, one line each.
