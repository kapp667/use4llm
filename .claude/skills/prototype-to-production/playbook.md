### Prototype to production

**You own what crosses from the prototype. Its code never crosses. You write production code fresh from what the prototype learned.**

This playbook starts after a prototype has run. The **Prototype** playbook of poteto-mode covers building the prototype. The **Refactoring** playbook covers keeping code and changing its structure. Every skill named in bold lives in the pstack plugin.

The owner is the human who set the goal. The agent that runs this playbook is never the owner. A standing rule that the owner wrote counts as the owner's word for the cases it names.

Three rules hold at every step.

- **Log every decision** in one decision log, per the **show-me-your-work** skill. Put the step number in the `phase` cell. The verification skill `verify-prototype-to-production` reads this log, and its SKILL.md gives the row kinds.
- **Re-plan at the end of each step, and at the end of each unit of step 7.** Compare the result with the plan. Log one `replan` row that says `kept` or `changed`, with the reason. Log one more row for each change, such as a new unit or a new order. A silent change fails the step.
- **Change the direction only with the owner's word.** The goal, the exit criteria, and a dropped claim change only with an `owner` row logged just before the change. Scope and product choices go to the owner. Settle language, design, and architecture questions yourself and log them. When an experiment can settle a choice, run it per the **Prototype** playbook and log a recommendation. When the owner corrects you, use the **correct** skill.

Skip a gate only with a `deviation` row that names the gate and the reason. Skip the gates of step 4 and step 8 only with an `owner` row in the same step. The lead's word alone never skips them.

A failed gate can show that an earlier step was wrong. Then log a return to step 3 or step 5, fix that step, and run every later gate again.

1. **Close the prototype.** Write the hypothesis verdict first: proved, refuted, or partial. Under it, list the runs and the numbers that prove it, each with a path a reader can rerun. For a partial verdict, list what stays unproven. The owner decides whether any verdict other than proved goes to production.
   Gate: the verdict and its evidence are written and committed. A summary without a rerunnable run is not evidence.

2. **Sort the prototype's artifacts by kind.** Write one table with one row per artifact. Put each artifact in exactly one bin.
   - **Stays.** Production code already. An artifact enters only when its row names the review and the test runs. They must show that the artifact was built through the full procedure of step 7, outside the prototype's rules, with its own tests. Step 7 re-verifies it: run its verification skills and its gates again. Step 7 does not rebuild it.
   - **Throwaway.** Everything else built during the prototype. That includes the prototype's code, its internal names, and every judge, golden, or expected output derived from that code.
   - **Knowledge.** What crosses in step 3.
   A judge is an independent check: a probe, golden, or acceptance script that states the expected result. A judge crosses only when it was written from the specification and not from the code. Check each judge by script first. jscpd between the judge and the spec that the prototype generated from the judge's model finds no copy. The judge rejects the claim's broken variant, as an independent judge does. Then an agent that reads the judge and the prototype code writes a verdict, `independent` or `restates the code`, with the line that shows it. It judges only what the scripts cannot see. That agent writes no production code. A judge written by an agent that saw the prototype code needs that verdict too.
   Gate: every artifact has one bin, and each crossing judge has an `independent` verdict on file. A judge without that verdict goes to throwaway.

3. **Write the handover as checks first.** Turn each lesson into something that runs:
   - judges that state the expected result, each with its pass predicate,
   - hidden checks that the production test writer does not see,
   - one failing test per behavior, per the **test-behavior-not-implementation** principle skill,
   - invariants and edge cases, each as a check,
   - one broken variant per claim that its check must reject.
   Then write a short inventory for what no check fits. The inventory covers decisions, refusal boundaries, tool traps with pinned versions, known mistakes, and open issues. Mark each open issue fix, carry, or drop. Give each row an example of the failure it prevents, per the **encode-lessons-in-structure** principle skill. Mark each measured number binding or free to move. Give each binding number its fail threshold and its noise floor. Add the defect classes that the prototype's blind checks kept finding. Step 7 turns them into gates. When a claim is contested, rerun the prototype run that backs it.
   Gate: each inventory row names its check or says why none fits. No row names a prototype function, file, or internal name.

4. **Separate the production worktree from the prototype's code.** The barrier covers throwaway code. Code in stays is production code already. Production agents work in a fresh worktree from trunk. Their briefs carry the handover of step 3 and never a path into the prototype's code. When the handover misses a case, the spec writer may run the prototype as a black box and log its output as a question. The spec writer never reads the prototype's code, and the spec decides the answer. Log one `copy-check` row per language of the code. Each later run of `check-run.py` then looks for copies with jscpd. jscpd misses some copies, as the `verify-prototype-to-production` skill says, so the worktree and the briefs are the barrier.
   Gate: `git ls-files <prototype-dir>` prints nothing in the production worktree, and no brief names a prototype code path.

5. **Settle the production shape before code.** Use the **architect** skill. Apply the **redesign-from-first-principles** and **foundational-thinking** principle skills. Draw the data types per the **type-system-discipline** principle skill and the boundaries per the **boundary-discipline** principle skill: inputs are parsed and refusals raised at the boundary, so nothing inside fails in silence. The prototype's design enters only through the handover of step 3. The author of the shape does not open the prototype's code. When two shapes stay open, or the choice is hard to undo, use the **arena** skill.
   Then a fresh agent that did not write the shape checks it blind, per the **architect** and **boundary-discipline** skills. It reads the shape and the handover only. Each component sits behind an interface with a written contract: its inputs, its outputs, its refusals, and what it never does. No caller reaches past that interface. The check runs once. The shape's author fixes its blocking findings, and the contract tests of step 7 prove the fixes, not a second check by an agent. The shape holds types, signatures, contracts and tables. Prose explains only what they cannot.
   Gate: the shape, its data types, its boundaries, its component contracts, and its unit list are written down before any production code exists, and the blocking findings of the blind check are fixed.

6. **Plan the units.** Put the scaffold unit first, then the riskiest units. Cut the build per the **sequence-verifiable-units**, **subtract-before-you-add**, and **outcome-oriented-execution** principle skills. Each unit names the handover claims it covers. When the build needs more than two PRs, write the plan per the **Multi-phase plan** playbook. Start that plan when the owner says go.
   Gate: every claim of step 3 belongs to a unit, or an `owner` row drops it.

7. **Build each unit.** Run the **Feature** playbook for the unit. Separate agents write the spec, the failing tests with hidden checks per the **tdd** skill, and the code. No agent writes both the tests and the code. Use the repository's own procedure where it has one. Then run the project's verification skills that cover the unit. Each unit writes or maintains two skills for what it builds. Its verification skill drives the production tool, with the **create-verification-skill** skill or the **maintain-verification-skill** skill. Its formal verification skill checks the unit's promise over every case of a stated scope, with the **create-formal-verification-skill** skill or the **maintain-formal-verification-skill** skill. When a change touches a shared file or language, use the **blast-radius** skill. Verify on the real artifact, per the **prove-it-works** principle skill.
   Close each unit per the lead procedure of the repository, such as "Close a unit" in `use-mode`, verification skills and formal verification skills included.
   The unit fails when any of these holds. Each condition names what checks it.
   - A test or judge restates the production code's rule instead of the expected result. The lead reads the diff.
   - A failure path or an undefined path has no test. The lead reads the diff.
   - A check reads a proxy instead of the real tool's output, such as a regex on generated text. The lead reads the diff.
   - A refusal claim is wider than what the tests show. The lead reads the diff.
   - The unit's handover claims give a different verdict than the prototype's judges, with no logged reason. The unit's run script runs the judges in TLC or the target tool, and each claim's broken variant must fail its test there.
   - A `copy-check` line fails. `check-run.py` runs it.

   Any hit fails the unit. No agent rereads the unit beyond the reviewer pass that the repository's own procedure names.

8. **Run the differential check.** Run every judge from step 3 against the production build. Each verdict must match the prototype's verdict. A difference is one of three things: a logged decision that changed the expected result, a prototype bug that a step 3 issue marked fix, or a production bug. Check each binding number against its fail threshold and noise floor from step 3, per the **explain-the-number** principle skill. Use the **benchmark-checklist** skill for a performance number.
   Gate: no difference without a log row, and no binding number past its threshold. A bug found here goes back to step 7.

9. **Retire the prototype.** Move its callers first: CI steps, scripts, docs, and skills that run its code. Then delete its code, or archive it where the repository has an archive rule. Keep its records: the verdict, the handover, and the decision log. Do this per the **migrate-callers-then-delete-legacy-apis** principle skill. Run the **maintain-verification-skill** skill on the verification skills that step 7 changed, and the **maintain-formal-verification-skill** skill on the formal ones.
   Gate: step 8 passed, every `copy-check` line of `check-run.py` passes, and no caller in the repository runs the prototype's code.

**Reply:** the verdict and its evidence, the artifact table, the handover with its checks and its inventory, the production shape, each unit with its gate results, the differential result, every logged deviation, what the owner still has to decide, and the log audit and the "Attention" section of the **show-me-your-work** skill.
