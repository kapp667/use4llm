# Step 5: close the round 2 blocking findings and cut the prose

Read `p2p/tla-plugin/briefs/common.md` first, then `p2p/tla-plugin/briefs/step5-shape.md`.

## Your task

The round 2 blind check of `p2p/tla-plugin/shape.md` is in `p2p/tla-plugin/evidence/step5-blind-findings-2.md`. Close its three blocking findings, and nothing else:

1. The b-12 to b-14 model copy keeps `os : OrderedSet(Integer)`, which the allow-list refuses. Name `os` in the model copy and in the oracle gap that issue 239 tracks, unless a handover claim already proves `OrderedSet`.
2. N1. Key every `ExpQuery` class on the range collection kind and the element type, in the same table as `StdOps` if that keeps one source of truth. Accept only the pairs a handover claim proves, and name the claim in each row. Refuse every other pair with `UNKNOWN_OPERATION`.
3. N2. Give the allow-list one row per `MModel` element kind and one closing rule: any element kind or property that the table does not list is refused. Accept constants, assumptions, the refinement map and attribute `init:` expressions, and add the IR field that carries the init value. Refuse data types, signals, imported models, and inactive or negated invariants, each with its own code. Check each proved claim's model against the new table with a grep over `handover/models/`.

Leave N3 to N9 alone. The lead files them in an issue, and the tests of step 7 settle them.

Then cut the prose. The owner asked for less of it.

- Delete the section "Blind check, round 1". The evidence files record the rounds.
- Where a type, a signature or a table row says it, delete the sentence.
- Keep every contract, the coverage table and the unit list.
- Target under 500 lines.

Redesign where a finding shows a wrong shape, per the principle skill `redesign-from-first-principles`. Read these pstack skills in full first: `architect`, and the principle skills `boundary-discipline`, `type-system-discipline`, `laziness-protocol` and `minimize-reader-load`.

## Inputs and limits

- `p2p/tla-plugin/shape.md`, `p2p/tla-plugin/evidence/step5-blind-findings-2.md`, `p2p/tla-plugin/handover/`, and the read-only USE checkout your kickoff names.
- Do not open the lead's scratch folder, any candidate design or any judge report. Do not open `prototypes/use-to-tla/translator/` in any checkout, nor `ModelValidator/`.

## Done means

- The coverage table maps all 74 claim ids with their status. Rerun your id check.
- One commit on the current branch of the worktree your kickoff names, with only `shape.md` changed, LF line endings, and a message that ends with `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>`. Do not push.

## Report

The commit hash, the line count, the section that closes each of the three findings, the allow-list check result for the proved claims, the commands you ran with their exit codes, and every bug you found and did not fix, one line each.
