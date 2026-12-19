# Step 3: the handover inventory

Read `p2p/tla-plugin/briefs/common.md` first. It holds the goal, the ambitions and the rules of this run.

## Goal

The production plugin is written fresh, from the handover only. Write down what the prototype learned that no check fits, so the production agents do not repeat its mistakes.

## Read

- `.claude/skills/prototype-to-production/playbook.md`, step 3.
- `p2p/tla-plugin/skills-map.md`, row "Handover, step 3". Read each skill it names in full.
- `p2p/tla-plugin/evidence/verdict.md` and `artifacts.md`.
- `prototypes/use-to-tla/RESUME.md`, `TLA-PROTOCOL.md`, `tla-protocol-log.tsv`, `analysis/recommendations.md`, `analysis/gaps.md`, the `tla-reference` skill under `.claude/skills/`, and the unit records under `prototypes/use-to-tla/units/` with their reviewer findings.
- The open issues of both repos, with `gh api "repos/kapp667/use4llm-plugins/issues?state=open&per_page=100"` and the same for `kapp667/use4llm`.

Do not open `prototypes/use-to-tla/translator/`.

## Write

`p2p/tla-plugin/handover/inventory.md`, through the `technical-writing` and `unslop` skills, with these sections. Each row gives an example of the failure it prevents and names its check, or says why no check fits.

1. **Decisions** that the production build must keep, with their log row.
2. **Refusal boundaries**: each construct the plugin must refuse, with the error message's meaning.
3. **Tool traps**: TLC, SANY and USE behaviors that bit the prototype, with the pinned versions.
4. **Known mistakes**: the defect classes that the prototype's blind checks and reviewer passes kept finding. Step 7 turns each into a gate.
5. **Open issues**: each one marked `fix`, `carry` or `drop`, with one line of reason.
6. **Numbers**: each measured number marked binding or free to move. A binding number gets its fail threshold and its noise floor.

No row names a prototype function, file of the translator, or internal name. Then run this from the worktree root. It must print nothing:

    grep -nE 'Ops\.java|Split\.java|Translator\.java|TlaCommand|UseOps|Step_call_|Prop_' p2p/tla-plugin/handover/inventory.md

Do not commit.

## Report

Under 200 words: rows per section, the defect classes in one line each, the issues marked `fix`, the check output, and every bug found and not fixed.
