# Shared rules for every agent of the TLA+ plugin run

Every brief of this run points here first. The run follows the playbook in `.claude/skills/prototype-to-production/playbook.md` and the repository's own procedure in `.claude/skills/use-mode/SKILL.md`.

## Order of procedures

The owner's word comes first, then `use-mode`, then the prototype-to-production playbook, then pstack's `poteto-mode` and its skills. See "Order of procedures" in `.claude/skills/use-mode/SKILL.md`.

## The goal

The production plugin generates a TLA+ spec from a transformed USE model and is never wrong in silence. Every generated spec, verdict or answer is right, or an explicit error with a message. A warning followed by a result counts as silent. An unproven construct stays an explicit refusal.

## Ambitions that never move

- The transformed USE is the reference. A hand-written TLA+ or PlusCal probe is its independent judge. USE 7.5 and the ModelValidator are not the reference.
- A TLA+ spec is generated from the USE model and never maintained by hand.
- Nothing wrong in silence, as above.

Oracles may move: goldens, earlier outputs and the prototype's own results. A gap with an oracle is accepted only with a log row that names the oracle, the file, the line and the ambition that justifies it.

## Rules

- The production code never copies the prototype's code. For this run, the prototype's code of step 4 is `prototypes/use-to-tla/translator/`. A production agent never opens it and gets the handover instead. The prototype's process tooling, `ci/`, `githooks/` and the unit records, stays in use and is not behind this barrier.
- One agent never writes both the tests and the code of a change. The spec writer, the test writer and the implementer are three agents.
- A change to USE itself follows use-mode's "Changes to USE itself" with no shortcut, down to the verification skills.
- Keep every file's line endings.
- The lead opens draft PRs to `TLA+` with use-mode's headings. Agents commit only what their brief asks and open no PR.
- The scaffold unit of step 6 sets the plugin's gate command, and every later brief names it. Until that command exists, the gate is CI on `TLA+`.
- The run's decisions live in `p2p/tla-plugin/decisions.tsv`. `prototypes/use-to-tla/tla-protocol-log.tsv` gets one row per closed step that points to it. A D2 to D4 decision carries its triage in the `why` cell, as use-mode's "Decide without asking" lists it.
- No session link, local path or personal data in any file, commit or post.
- Do not touch the ModelValidator.

## Report

Each step with its command and exit code, every bug found and not fixed in one line each, and the principles that shaped a decision.
