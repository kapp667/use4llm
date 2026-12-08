# Step 5: graft the production shape

Read `p2p/tla-plugin/briefs/common.md` first, then `p2p/tla-plugin/briefs/step5-shape.md`, the brief the three candidates got. Your output must meet every point of that brief.

## Your task

Phase E of pstack's `arena` skill. Read that skill in full first. Write the one production shape of the plugin, `p2p/tla-plugin/shape.md`, from candidate 3 as the base. Fold in the grafts below by hand, so that the result keeps one mental model, per the principle skill `redesign-from-first-principles`. Do not paste sections mechanically.

## Inputs

All in the scratch folder your kickoff names:

- `cand-1/shape.md`, `cand-2/shape.md`, `cand-3/shape.md`: the candidates.
- `judge.md`: the cross-judge's scores, grafts and contradictions.

Do not open `prototypes/use-to-tla/translator/` in any checkout, nor `ModelValidator/`.

## Grafts into candidate 3

From candidate 1:

1. Claims b-12 to b-14 share `models/b/probe-soil.use` with the refused b-15 and b-16. A refusal writes no spec, so b-12 to b-14 run on their own model without the refused operations. Record this as an oracle gap that issue 239 tracks.
2. One stage raises both halves of b-62, the step error and the three invariant errors, so that all four errors print.
3. The `Exploration` sum type, so a forbidden `VIEW` combination cannot be written.
4. On a refusal, delete the spec files of an earlier run in the output folder.

From candidate 2:

5. A broken variant is a typed `Program -> Program` change, not a patch on generated text.
6. A build test that only the reader imports `org.tzi.use.uml`.
7. A test that the ids of the coverage table equal the ids of the claim files.

## Corrections the judge found

- Claim a-17 is refused by USE's own parser. The plugin never runs on it. Map it to USE, not to a plugin component.
- `MEitherStatement` and `MWithStatement` have empty `processWithVisitor` bodies (kapp667/use4llm issue 53). The shape must not rely on `MStatementVisitor` for bodies. Keep candidate 3's switch with a refusing `default`.
- A zero divisor gives undefined in USE, because `ExpStdOp.eval` catches the Java division error. The spec must give the same undefined value, not stop TLC with `Assert`.
- TLC integers overflow with an explicit error (inventory 3.9). USE's Java `int` wraps with no error (kapp667/use4llm issue 54). State what the plugin does at that boundary. An explicit TLC error is not silent.

## Settled answers

- The plugin writes TLA+ directly, not PlusCal through `pcal.trans`.
- `div` and `mod` are translated with operators that truncate toward zero. They land with an exhaustive judged claim, for a in -20..20 and b in -5..5 with 0 included, in the same unit as claim a-4.
- An `await` inside a nested block is refused.

## Add at the end

A section "Synthesis" that names the base and why, the judge's verdict, each graft with its source candidate, what was rejected and why, and where the candidates converged.

Keep `shape.md` under 550 lines. Write it per pstack `technical-writing` and `unslop`, in English. Commit only `p2p/tla-plugin/shape.md` on the current branch of the worktree your kickoff names, with a message that ends with `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>`. Do not push.

## Report

The commit hash, the line count, the commands you ran with their exit codes, and every bug you found and did not fix, one line each.
