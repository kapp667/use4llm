# Spec writer: unit U7, `ENABLED` in USE (kapp667/use4llm)

Read first, in full, and follow it except where this file says otherwise:
`$PLUGINS/.claude/skills/use-mode/briefs/brief-spec-use.md`.
This is a feature, not a bug, so there is no issue to read. The spec measures today's behaviour
and states the required behaviour as claims.

## Goal
The forks give an LLM formal verification in an agentic flow where the USE model, the code and
later model updates stay linked. For work that extends USE's language toward TLA+, the
transformed USE is the reference and a hand-written TLA+ or PlusCal probe is the independent
judge. USE must never report success wrongly: every answer is right, or an explicit error.

The prototype exists to decide one hypothesis, cheaply: a TLA+ spec generated from a USE model
means what the transformed USE does. Apply pstack's Laziness Protocol
(`$PSTACK/skills/principle-laziness-protocol/SKILL.md`).
Cut the thinnest slice that settles the question below, and refuse the rest with a message.

Since U9 and U4a (fork `TLA+` a3138cc), USE has processes. A class with one `process`
operation makes each instance a process. The shell command `step p n m ...` runs one PlusCal
step. `await` disables a step, and so does an empty `with` range or a false `await` in every
branch of an `either`. TLA+'s `ENABLED A` is true in a state when action `A` has a successor
there. The roadmap's U7 row, in `prototypes/use-to-tla/analysis/roadmap.md` section `### U7`,
proposes `enabled self.lock.acquire()` over an operation's precondition. Decide whether that
form, or one over a process step such as `enabled p` meaning "process p can take a step now", or
both, gives the thinnest slice that TLC's `ENABLED` judges.

Read these in the plugins checkout `$PLUGINS` (branch `TLA+`):
- the roadmap section `### U7`;
- the precedents `units/u4a-either/evidence/` and `units/u9a-process/evidence/` (spec, triage,
  fix-1.diff);
- the `tla-reference` playbooks `.claude/skills/tla-reference/playbooks/tla.md` and `tlc.md`
  on `ENABLED`, and where TLC can evaluate it (invariants, properties, action constraints).

## The semantic question to settle first
1. In which USE expressions may `enabled ...` stand: invariants, `?` queries, an `await`?
2. What it means for a process at each pc, including one that is done, one blocked on an
   `await`, and one whose `either` has every branch disabled.
3. Measure the answers on a TLA+ or PlusCal probe of two processes with a lock, checked by TLC
   (`$TLA2TOOLS` in `$SCRATCH/s3env.sh`).
   Give the value of `ENABLED` for each process in each reachable state.

Say what a call outside a process does with it, and what the thinnest slice refuses.

## Where
- `<worktree>` is `$SCRATCH/use-u7`
  (branch `feat-enabled`, the fork's `origin/TLA+` a3138cc). Read only, and change nothing there.
- `<evidence>` is `$SCRATCH/u7/evidence`.
- `$WORK` is `$SCRATCH/u7/work`.
- The USE home with `etc/` is `$USE_RELEASE` from the env file above. `use -nogui -nr` reads
  stdin, so close it. The disk is small, so delete TLC state folders once you have read them.
- Use the ShellIT command from the base brief as written. Do not add `-o`: Maven must download
  one surefire provider.

## Decision record (use-mode "Decide without asking", class D4)
Before the claims, write `<evidence>/triage.md`, at most 25 lines. It gives:
- the decision, and its class D4;
- the ambitions and the oracles at stake;
- the forms considered and the forms rejected;
- the proof, as a command;
- the reversal criterion.

Apply pstack `blast-radius`
(`$PSTACK/skills/blast-radius/SKILL.md`)
to the safety fact: no model of USE's test corpus changes behaviour. Check that `enabled` as a
new keyword breaks no model or identifier in the corpus. If it does, choose a form that does not.

## What the spec must settle, by measurement
1. Today: what USE does with the form, which should be a parse error.
2. The semantics above, with the probe and TLC's `ENABLED` values.
3. Claims a test can check, each with its model, command file and expected output. Test sets
   whose iteration order differs from their printed order, such as `Set{5,7,9}`. U4a's spec
   missed a bug because its sets were `Set{1,2}`.
4. The root of the change: files and methods, the smallest change in plain words, and the tests
   to copy.
5. For the translator unit: the expected `ENABLED` values in every state of the toy, and how the
   translator should write the form.

Try the change in a scratch copy under `$WORK`. Run your claims, ShellIT and
`mvn -pl use-core test` on it. Save the tried diff as `<evidence>/fix-1.diff`, without test
files. Keep each file's line endings: run `file` on every changed file before you save the diff.

Budget: $5. Report as the base brief says, plus the triage path, the form chosen and the forms
rejected, the number of files the tried diff touches, and what you left out and why.
