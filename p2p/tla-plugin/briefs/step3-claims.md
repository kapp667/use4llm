# Step 3: the handover as checks, one claims file per construct group

Read `p2p/tla-plugin/briefs/common.md` first. It holds the goal, the ambitions and the rules of this run.

## Goal

The production plugin is written fresh, from the handover only. Turn what the prototype proved about your constructs into checks that a production test writer can run, with no prototype code, function or internal name in them.

## Read

- `.claude/skills/prototype-to-production/playbook.md`, step 3.
- `p2p/tla-plugin/skills-map.md`, row "Handover, step 3". Read each skill it names in full.
- `p2p/tla-plugin/evidence/verdict.md`, `artifacts.md`, `judges-a.tsv`, `judges-b.tsv`. The owner consented that only the proved scope goes to production. Every unproven construct stays an explicit refusal with a message.
- `prototypes/use-to-tla/analysis/tla-inventory/tla-inventory.tsv`, the rows of your categories.
- The judges, probes, input models and unit records under `prototypes/use-to-tla/` that back your rows.

Do not open `prototypes/use-to-tla/translator/`. You need the behavior, not the code.

## Write

All paths are under `p2p/tla-plugin/handover/`. Your letter `<L>` is in your prompt.

1. `claims-<L>.tsv`, tab-separated, with this header:

       id	construct	status	input	scenario	expected	judge	predicate	broken_variant	binding

   - `id`: `<L>-<n>`.
   - `status`: `proved` or `refused`. A `refused` claim expects the explicit error and its message, and is a check too.
   - `input`: the USE model, copied to `models/<L>/<name>.use`.
   - `scenario`: what the user runs, in USE terms: the model, the constants, the shell commands. Name no plugin command. The production shape picks those.
   - `expected`: what TLC or USE must show: a verdict, a state count, a counterexample length, or an error text.
   - `judge`: the hand-written judge, copied to `judges/<L>/`, or `none` for a refusal. Copy only judges marked `independent` in `judges-*.tsv`.
   - `predicate`: the pass rule in one line, such as "TLC's distinct states equal the judge's".
   - `broken_variant`: one wrong generator this check must reject, in one line, such as "a spec that drops the empty set".
   - `binding`: `yes` when the number must hold in production, with its fail threshold and noise floor, or `no`.
2. Hidden checks: for about one claim in five, the riskiest, write the row to `<scratch>/p2p/hidden/claims-<L>.tsv` instead, where `<scratch>` is in your prompt. Do not commit that folder and do not name it in any repo file.
3. The doubtful judges in your scope: `Civstat.tla`, `s4/Judge.tla`, `u9c/*Atomic.tla` and `u5/MapAttr.tla`. Keep or drop each, with one line of reason in `doubtful-<L>.md`. A judge that restates a translator choice instead of USE semantics is dropped and its claim gets a new expected result written from the semantics.

## Check

Run this from the worktree root before you report. It must print nothing:

    grep -rnE 'Ops\.java|Split\.java|Translator\.java|TlaCommand|UseOps|Step_call_|Prop_|O_[A-Z]' p2p/tla-plugin/handover/ | grep -v '^p2p/tla-plugin/handover/judges/'

Each copied judge must still parse: run SANY from `tla2tools.jar` on it once. The jar's pinned path is in `prototypes/use-to-tla/ci/tla-ci.sh`. Do not run `tla-ci.sh` in full.

Do not commit.

## Report

Under 200 words: claims per status, the count of hidden claims, your keep or drop on each doubtful judge, rows of your categories with no claim and why, the check output, and every bug found and not fixed.
