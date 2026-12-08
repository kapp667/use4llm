# Skills for each design and verification task of the run

## Run settings

- Trunk is `origin/TLA+`.
- The prototype's code of step 4 is `prototypes/use-to-tla/translator/`. The prototype's process tooling, `ci/`, `githooks/` and the unit records, stays in use and is not behind the barrier.

## Skills per task

The lead picks these by walking pstack's poteto-mode before each brief. Each brief names the skills of its row, and the agent reads each in full before it acts. A row changes only with a log row.

| Task | Playbook or skill | Principle skills |
|---|---|---|
| Handover, step 3 | `show-me-your-work` for the inventory rows, `technical-writing`, `unslop` | `encode-lessons-in-structure`, `test-behavior-not-implementation`, `explain-the-number`, `build-the-lever` |
| Production shape, step 5 | `architect`, then `arena` with 3 runners | `foundational-thinking`, `redesign-from-first-principles`, `exhaust-the-design-space`, `model-the-domain`, `type-system-discipline`, `boundary-discipline`, `minimize-reader-load` |
| Blind check of the shape, step 5 | `architect`, `interrogate` when a finding is contested | `boundary-discipline`, `type-system-discipline`, `minimize-reader-load` |
| Unit plan, step 6 | Multi-phase plan playbook | `sequence-verifiable-units`, `subtract-before-you-add`, `outcome-oriented-execution`, `foundational-thinking` |
| Each unit, step 7 | use-mode's "One bug, three roles" and "Close a unit", with the Feature playbook as method only | none |
| Spec writer, step 7 | Feature playbook, project skill `tla-reference` for every TLA+ or TLC question | `boundary-discipline`, `model-the-domain` |
| Test writer, step 7 | `tdd` | `test-behavior-not-implementation` |
| Implementer, step 7 | Feature playbook | `laziness-protocol`, `type-system-discipline`, `boundary-discipline`, `minimize-reader-load` |
| Verification of a unit, step 7 | project agent `tla-reviewer` at unit close, non-blocking, a blind check of the step 7 fail conditions by a fresh agent that wrote no part of the unit, blocking, `create-verification-skill` or `maintain-verification-skill`, `create-formal-verification-skill` for a promise tests rarely reach, `blast-radius` for a shared file | `prove-it-works`, `test-behavior-not-implementation` |
| Differential check, step 8 | `benchmark-checklist` for a performance number | `prove-it-works`, `explain-the-number` |
| Retirement, step 9 | `maintain-verification-skill`, `maintain-formal-verification-skill` | `migrate-callers-then-delete-legacy-apis` |
| Any prose | `technical-writing`, `unslop` | none |
