---
name: maintain-proof-chain-roadmap
description: Bring the proof-chain roadmap, its gap annex and the README line that links them back in line with the repository. Checks each piece of evidence of the gap inventory, regenerates the gap table, updates the stage status and the README line, then runs the prose pass. Use only when the owner calls /maintain-proof-chain-roadmap.
disable-model-invocation: true
---

# Maintain the proof-chain roadmap

The owner runs this skill by hand. CI does not run it.

Paths are relative to the repository root. The pstack skills named below are at `skills/<name>/SKILL.md` in the pstack plugin folder.

## Files

| File | Role |
|---|---|
| `docs/proof-chain-roadmap.md` | The roadmap: principles, judges, statuses and the nine stages |
| `docs/proof-chain/chain-gaps.tsv` | One row per element, one status per tool, and the evidence for the row |
| `docs/proof-chain/chain-gap-items.tsv` | The numbered gaps and probes, each tied to a stage |
| `docs/proof-chain/chain-gaps.md` | The gap table. `scripts/chain_gaps.py` generates it. Never edit it by hand |
| `README.md` | The paragraph that links the roadmap and the annex |
| `scripts/chain_gaps.py` | The checker. It exits 1 when a piece of evidence or a cross-reference does not hold |

The checker reads the TSV files and `plugins/TlaPlugin/src/main/java/org/tzi/use/tla/api/RefusalCode.java` from the repository root, wherever you run it from. Its docstring lists the evidence tokens and every error it reports.

## Steps

1. Run `python3 -I .claude/skills/maintain-proof-chain-roadmap/scripts/chain_gaps.py --check`.
2. For each `ERROR` line, read what the repository says now.
   - If the cited file moved and its content did not change, update the path in the evidence.
   - Otherwise, change the cell's status to what the repository shows. A `missing` cell needs a gap, and an `unknown` cell needs a probe. Remove the gap or the probe of a cell that is no longer `missing` or `unknown`.
   - Never edit evidence only to make the check pass.
3. Repeat step 1 until it exits 0.
4. Run the checker without `--check` to regenerate `docs/proof-chain/chain-gaps.md`.
5. In the roadmap, make each stage match the annex. Mark the stage in progress in its heading. Update the gap and probe ids that each stage names. For stage 0, write the measured numbers and the commit you read them at, and link the file they come from.
6. Make the README paragraph name the same judges and the same number of stages as the roadmap.
7. Apply pstack `technical-writing` and `unslop` to every text you changed, rule by rule. Change wording only.

## Done when

- `chain_gaps.py --check` exits 0, and a second run without `--check` leaves `chain-gaps.md` unchanged.
- Every stage, gap id and count in the roadmap and the README matches the annex at your head.
- `bazel test //ci:links_test` passes.
