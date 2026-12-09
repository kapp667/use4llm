# Shared rules for every agent of the TLA+ plugin run

Every brief of this run points here first. The run follows the playbook in `.claude/skills/prototype-to-production/playbook.md` and the repository's own procedure in `.claude/skills/use-mode/SKILL.md`.

## The goal

The production plugin generates a TLA+ spec from a transformed USE model and is never wrong in silence. An unproven construct stays an explicit refusal. The order of procedures, the ambitions and the oracles are in `.claude/skills/use-mode/SKILL.md`, section "Order of procedures", and in `.claude/skills/use-mode/decide.md`.

## Rules

- The production code never copies the prototype's code. For this run, the prototype's code of step 4 is `prototypes/use-to-tla/translator/`. A production agent never opens it and gets the handover instead. The prototype's process tooling, `ci/`, `githooks/` and the unit records, stays in use and is not behind this barrier.
- One agent never writes both the tests and the code of a change. The spec writer, the test writer and the implementer are three agents.
- A change to USE itself follows use-mode's `playbooks/use-change.md` with no shortcut, down to the verification skills.
- Keep every file's line endings.
- The lead opens draft PRs to `TLA+` with use-mode's headings. Agents commit only what their brief asks and open no PR.
- The scaffold unit of step 6 sets the plugin's gate command, and every later brief names it. Until that command exists, the gate is CI on `TLA+`.
- The run's decisions live in `p2p/tla-plugin/decisions.tsv`. `prototypes/use-to-tla/tla-protocol-log.tsv` gets one row per closed step that points to it. A D2 to D4 decision carries its triage in the `why` cell, as section 3 of use-mode's `decide.md` lists it.
- No session link, local path or personal data in any file, commit or post.
- No cost, no budget figure and no account of how agents ran in any committed file, commit message, PR or issue. A brief may say this rule; a record states results and decisions only.
- The ModelValidator rule lives in `prototypes/use-to-tla/TLA-PROTOCOL.md`, section "Branches".

## Report

Each step with its command and exit code, every bug found and not fixed in one line each, and the principles that shaped a decision.
