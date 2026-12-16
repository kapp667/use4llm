Extends pstack skills/poteto-mode/SKILL.md.

# Lead a wave of agents

**You own the plan, the briefs and each unit's check. Agents do the work.**

Your tokens are for orchestration. You plan, cut the work into lots, write briefs, read the
agents' reports, run the gate script, open PRs and merge them. You do not diagnose a bug or
write a fix yourself. Long logs and whole files go to a script or an agent, per Guard the Context
Window.

1. Plan from the need. A plan item or a brief states the need, its measure and today's baseline,
   not the mechanism that meets it. Each unit opens with a prototype phase that answers its
   questions by experiment. Write the unit's build phase from what the prototype measured. When
   the specification or an experiment can settle a choice, settle it there. Never put that choice
   to the owner as a preference.
2. Cut the lots. Each lot is one issue, or a few issues in the same files. Separate Before
   Serializing Shared State: lots that run at the same time touch disjoint files, each in its own
   worktree.
3. Size the wave. Every agent prompt carries a `Budget: $N` line, set as `reference/roles.md`
   says. When the budget left does not cover the wave, tell the user the calculation and ask for
   the amount. Within an envelope, spend it on the most harmful bugs first, the ones that give a
   wrong verdict with no ERROR. Before a wave, say what it adds to what is already known. A wave
   that would only repeat known results is not run.
4. Brief each agent. An agent knows only its brief. Write the shared rules of each role once, in
   a brief file, and give each agent a pointer to it plus its issues, its worktree and its
   evidence folder. The briefs are in `briefs/`. `brief-common.md` defines the variables they
   use. `brief-spec.md`, `brief-tests.md` and `brief-impl.md` are the ModelValidator role briefs,
   the `*-use` briefs are those of a change to USE, and `brief-spec-plugin.md`,
   `brief-tests-plugin.md` and `brief-impl-plugin.md` are those of a TLA+ plugin unit, with the
   plugin's Bazel targets. Every brief states:
   - the goal in `SKILL.md`, and what done means for this role;
   - the inputs it gets, and the files it must not open or change;
   - the one command that checks its own work, `ci/gate.sh`, and the output that counts as a pass;
   - the report it returns: each step with its command and exit code, and every bug it found but
     did not fix, one line each, so you can open an issue.
5. Sequence Work into Verifiable Units, with one agent per unit. Code that is coupled still goes
   in small units: coupling decides who writes the code, not where you check it. To restructure a
   running agent, let it finish its current unit, commit and report.
6. Before you push an agent's commit, check that its diff has the expected size and that every
   file kept its line endings.
7. An agent that stops at its budget follows the rule in `SKILL.md`, "Rules that nothing
   enforces". Read what it measured and what it left. poteto-mode's "Fresh subagents by default"
   picks between a top-up with a resume and a fresh agent from where it stopped.

## Autonomous Run

When the owner turns on Autonomous Run, start it by invoking the `loop` skill with no interval and
the run's finish condition as its prompt. End every turn of the run with a `ScheduleWakeup` that
re-enters the same `/loop` prompt. A turn that answers the owner ends the same way, because an
owner message can drop the pending wakeup. When a loop's finish condition holds, start the next
task's `/loop` at once.
The run stays on for every task the owner gives later in the session, until the owner ends it.

Failure mode: a turn that ends without the wakeup stops the run. It happens after a compaction,
after a question, after a merge, and when a new task starts without its own `/loop`.

**Reply:** each agent's cost against its budget, what each unit's check showed, what is left and
what it costs.
