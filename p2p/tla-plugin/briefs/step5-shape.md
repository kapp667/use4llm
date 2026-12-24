# Step 5: the production shape of the TLA+ plugin

Read `p2p/tla-plugin/briefs/common.md` first. It holds the goal, the ambitions, the order of procedures and the rules of this run.

## Your task

Design the production shape of the plugin that generates a TLA+ spec from a transformed USE model. Write no code. Your output is one design document, `shape.md`, in the output folder your kickoff names, plus a short rationale at its end. The rationale names the alternatives you considered and why you rejected each.

The production code goes in `TlaPlugin/` of kapp667/use4llm-plugins. You may propose another place only with a reason.

## Inputs

Work in the plugins worktree and the USE checkout that your kickoff names. Read these:

- `p2p/tla-plugin/handover/inventory.md`: the decisions to keep, the refusal boundaries, the tool traps, the known mistakes, the open issues and the numbers.
- `p2p/tla-plugin/handover/claims-a.tsv` and `claims-b.tsv`: the 74 public claims. Each claim has a USE model, a hand-written judge, a predicate and a broken variant. The models are under `handover/models/`, the judges under `handover/judges/`.
- `p2p/tla-plugin/evidence/verdict.md`: what the prototype proved, and what stays a refusal.
- In the USE checkout: the plugin API under `use-gui/src/main/java/org/tzi/use/runtime/` and `use-gui/src/main/java/org/tzi/use/main/shell/runtime/`, `manual/plugins.md`, and the metamodel under `use-core/src/main/java/org/tzi/use/uml/` that the plugin reads. Read only what the shape needs.
- The project skill `tla-reference` for any TLA+, PlusCal or TLC question.

Do not open `prototypes/use-to-tla/translator/`, in any checkout. Do not open or change `ModelValidator/`. You need the behavior that the handover states, not the prototype's code.

## What the document must settle

1. **Data types.** The types that carry a USE model into a TLA+ spec. Make illegal states unrepresentable. Say which input is parsed where.
2. **Components and contracts.** Each component sits behind an interface with a written contract: its inputs, its outputs, its refusals with their message, and what it never does. Name the one owner of each piece of state.
3. **Boundaries.** Where input is parsed, where a refusal is raised, and how a refusal reaches the user as an explicit error. Nothing inside a component fails in silence. A warning followed by a result counts as silent.
4. **The source of truth for the model.** The plugin reads USE's parsed model, never the model's text.
5. **The entry point.** How the user runs it: a USE shell command, a plugin action, or both. Keep the API small.
6. **The check seam.** How a test runs the plugin on a handover model and compares the TLC result with the claim's judge, so that the scaffold unit of step 6 can build a differential harness from the claims' predicates.
7. **Coverage.** A table that maps every claim id of `claims-a.tsv` and `claims-b.tsv` to the component that answers it. Mark each refused construct with the component that refuses it.
8. **Two open questions.** Give a recommended answer and its reason for each.
   - An `await` inside a nested block. The verdict refuses it, and an earlier log row translated it. Say whether the plugin refuses it or translates it, and on what evidence.
   - Integer division. USE gives `-7 div 2 = -3` and `-7 mod 2 = -1`. TLA+ gives `-7 \div 2 = -4` and `-7 % 2 = 1`. Say how the generated spec keeps USE's meaning, or whether the plugin refuses the construct. Issue 233 tracks this.

Before you write, read these pstack skills in full and apply them: `architect`, and the principle skills `foundational-thinking`, `redesign-from-first-principles`, `model-the-domain`, `type-system-discipline`, `boundary-discipline` and `minimize-reader-load`. Say in the rationale which principle changed which choice.

Write the document per pstack `technical-writing` and `unslop`, in English.

## Report

The path of `shape.md`, the commands you ran with their exit codes, and every bug you found and did not fix, one line each.
