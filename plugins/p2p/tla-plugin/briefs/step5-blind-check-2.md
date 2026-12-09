# Step 5: blind check of the production shape, round 2

Read `p2p/tla-plugin/briefs/common.md` first, then `p2p/tla-plugin/briefs/step5-blind-check.md`. That brief holds the questions, the inputs and the rules of a blind check, and they all hold here.

## Your task

You wrote no part of the shape and did not run round 1. Round 1 found the findings in `p2p/tla-plugin/evidence/step5-blind-findings.md`. A fix changed `p2p/tla-plugin/shape.md` and listed each change in its section "Blind check, round 1".

1. For each of B1 to B5, M1, M2, M5, M8, M9, M10, M11, M12, M15 and M17, say whether `shape.md` now closes it, with the line that shows it. Do not trust the section "Blind check, round 1". Check the shape itself.
2. Check the allow-list of model features against the handover. For every claim marked as proved in `handover/claims-a.tsv` and `handover/claims-b.tsv`, open its model under `handover/models/` and check that the allow-list accepts every feature the model uses. Name each proved claim whose model the shape would refuse, with the feature and the refusal code. A refused proved claim is blocking unless the shape names a model copy for it and the oracle gap it opens.
3. Look for a new blocking finding that the fix introduced, using the five questions of the round 1 brief.

M3, M4, M6, M7, M13, M14 and M16 stay open on purpose. Do not report them again.

## Output

Return your findings as text in your report, in the format of the round 1 brief, ending with one line `BLOCKING: <n>`.

## Report

The findings, the blocking count, and the commands you ran with their exit codes.
