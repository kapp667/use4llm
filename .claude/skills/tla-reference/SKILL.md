---
name: tla-reference
description: Checked reference on TLA+, PlusCal and TLC for the USE to TLA+ work. Read the playbook that matches the question before writing, reviewing or judging a TLA+ spec, a PlusCal probe or a TLC configuration. Every rule is backed by an example that runs on the pinned tla2tools.jar.
---

# TLA+ reference

The skill has three playbooks, one per tool. Read only the one your question needs.

- `playbooks/tla.md`: the TLA+ language and its standard modules. What each operator means,
  actions and frames, `UNCHANGED`, stuttering, fairness, temporal operators, and the mistakes
  that change a spec's meaning without an error.
- `playbooks/pluscal.md`: how the PlusCal translator turns an algorithm into TLA+. Labels and
  `pc`, where a label is required, `await`, `either`, `with`, `goto`, processes, procedures,
  macros, fairness, and what each construct becomes in the translation.
- `playbooks/tlc.md`: how TLC checks a spec. The configuration file, deadlock checking,
  invariants and properties, symmetry, `VIEW` and action constraints next to liveness, model
  values, the state space, reading an error trace, and the results that look like a pass and
  are not.

## How a rule is kept true

Each rule in a playbook cites the example that proves it, as `examples/<topic>/<name>`. An
example is `<name>.tla`, an optional `<name>.cfg`, and `<name>.expect`, which lists the fixed
strings the tool output must contain. `check.sh` runs every example on the pinned jar and
prints `ALL EXAMPLES PASS`. `prototypes/use-to-tla/ci/tla-ci.sh` runs `check.sh`. A rule with no
example is marked `unproved` and says why.

The sources are the pinned jar first, then the documents that
`prototypes/use-to-tla/ci/tla-refs.sh <dir>` gathers: Lamport's *Specifying Systems*, the
PlusCal manual (C syntax), the TLA+ summary and the TLA+ tools guide. A playbook cites them by
document and section. When a document and the jar disagree, the jar wins and the playbook says so.
