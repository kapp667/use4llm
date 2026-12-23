---
name: verify-tla-plugin-steps
description: Check that the TLA+ the plugin generates for a settings step means what the USE call does, for every body of a stated scope (assignment, if, skip, assert, object creation, link insertion, with and without a precondition) from every state of one object with an Integer and a Boolean attribute. USE's state after the call is compared with TLC's successors of the generated action. Use after any change to BodyLowering, ExprLowering, Emitter or Prelude, or when asked whether a generated step means what the USE call means.
---

# Verify that a generated settings step means what the USE call does

The USE home is `bazel-bin/use-assembly/use_home`, built by `bazel build //use-assembly:use_home` (the `use-gui.jar` and the plugin jars of `lib/`).

Paths are relative to the repository root. `<USE home>` is a USE home of the fork's `TLA+` build. `<plugin jar>` is `bazel-bin/use-assembly/use_home/lib/plugins/TlaPlugin.jar`. `<tla2tools.jar>` is the pinned TLC jar.

## The promise

For every settings-step body in the scope and every state in the scope, the set of USE states after the call equals the set of TLC successors of the generated action. A failed call gives the empty set on both sides. A failed USE assert is matched by TLC's `Assert` error with the same condition text.

The harm if it breaks: the generated spec reaches states that USE never reaches, or misses states that USE reaches, and TLC reports a verdict about a model the user did not write. No refusal tells the user.

## Tools and why

No verifier runs on the plugin's Java code, so the check runs the real artifacts on every case. The USE shell is the oracle for the meaning of a call. TLC is the judge of the generated spec. Python builds the models, reads both outputs and compares them. The check does not use a hand-written spec.

## Run it

1. Build the USE home with `bazel build //use-assembly:use_home`. The plugin jar is `bazel-bin/use-assembly/use_home/lib/plugins/TlaPlugin.jar`. Java 21 is required. The plugin's own gate, `plugins/TlaPlugin/gate.sh`, takes no argument and runs as `//plugins/TlaPlugin:gate_test`.
2. Run the check with the skill's own `ci.sh`. It needs no privilege and writes only to a temporary folder and to the store of passed chunks.

```sh
.claude/skills/verify-tla-plugin-steps/ci.sh bazel-bin/use-assembly/use_home bazel-bin/use-assembly/use_home/lib/plugins/TlaPlugin.jar <tla2tools.jar> <work dir>
```

To run part of the scope, call the script itself:

```sh
python3 -I .claude/skills/verify-tla-plugin-steps/steps_check.py <USE home> <plugin jar> <tla2tools.jar> [--jobs N] [--limit N] [--keep DIR]
```

It prints the scope and the case count, then `PASS <n> cases` with exit 0, or `FAIL` with the findings and exit 1. 0 cases is a failure. `--limit N` runs the first N bodies. `--keep DIR` keeps each chunk's model, USE transcript, generated spec and TLC dumps. `--store FILE` sends a chunk to TLC only when its digest is not in `FILE`, and adds the digest of each chunk that passes. `--always N`, 40 by default, sends the chunks of the first N bodies to TLC on every run. A full run judges 7524 cases in 279 bodies and takes about 40 minutes on 4 cores with `--jobs 4`, because chunks of cases each start a TLC process. Read every failing result with the pstack `/statechart` skill when you need the step sequence behind a TLC error.

### JVM flags

Each TLC run is tiny, so its cost is JVM start-up and JIT. `run_tlc` starts `java -XX:+UseParallelGC -XX:TieredStopAtLevel=1 -XX:SharedArchiveFile=<archive>`. `TieredStopAtLevel=1` keeps the C1 compiler only. The archive is an AppCDS archive of TLC's classes. `build_cds` makes it once per run, in the work folder, from one TLC run on a small spec. When it cannot build the archive, it prints a line and TLC runs without it. Every case still gets its own JVM, and no state is shared between runs.

The flags change no verdict. The dump of each case's TLC result on the first 40 bodies (kind, successor set or assert text) was identical to the dump with `-XX:+UseParallelGC` alone, in 15 runs of 672 cases. Medians on 4 cores, before and after:

- 20 bodies, `--jobs 1`, 5 runs per side. Wall 36.4 s, then 24.8 s. CPU 82.7 s, then 45.2 s.
- 40 bodies, `--jobs 4`, 6 and 5 runs. Wall 171.8 s, then 100.4 s. CPU 449 s, then 220 s.

`-XX:+UseSerialGC` and `-Xms64m -Xmx256m` gave no gain beyond the noise, so they are not set. The flags are part of `steps_check.py`, so a change to them changes every chunk digest.

## The scope

- Model: class `C` with `objects="1"`, attributes `n : Integer` and `b : Boolean`, and no `init:`. Class `D` with `objects="1"`. Association `CD` between `C[*]` and `D[0..1]`. Chunks of operations go into one model, each called `op<k>`.
- States: `n` in `{0, 1, 2, undefined}`, `b` in `{true, false, undefined}`. A body that names `d` also starts from `D` empty, `D` present without a link, and `D` present with its link (36 states). Other bodies start from `D` empty (12 states).
- Bodies, with `e` in `{0, 2, self.n + 1, self.n}` and `f` in `{self.b, not self.b, self.n < 2, self.n.isUndefined()}`: the empty body, one statement from `self.n := e`, `self.b := f`, `assert f`, `d := new D`, `insert (self, d) into CD`, or `if c then x else y end` with `c` in `{self.b, self.n < 2}` and `x`, `y` in five statements and the empty branch. Each of these runs with no precondition and with `pre self.n < 2`. Also every sequence of two statements from seven, and every `if` followed by a statement, which checks that the rest of the body reaches both branches. The exact lists are `atoms`, `BRANCHES`, `SEQ`, `IF_CONDS` and `TAILS` in `steps_check.py`.
- Depth: a statement nests at most one `if`, because the plugin refuses a nested block. This is depth 2.

### Cuts against spec section 5.2

The spec asks for every body of depth 2 or less. The check builds a subset of them.

- Sequences hold exactly two statements, from seven. No sequence of three, and no sequence inside a branch. Reason: the count grows with each statement, and a pair is the smallest body in which one statement can disturb another.
- An `if` condition is `self.b` or `self.n < 2`, not each of the four `f`. Reason: these two cover a Boolean attribute and a comparison. All four `f` are still checked as `assert` conditions.
- A branch holds one statement or none. Reason: the plugin refuses a nested block, and the `if` followed by a statement covers the rest of the body.
- A body that does not name `d` starts from `D` empty only (12 states, not 36). Reason: such a body never reads `D` or `CD`.
- The broken variant gives a TLC parse error, not `Successor state is not completely specified`. Reason: dropping `UNCHANGED` removes a conjunct that the continuation form needs to parse.

## How a case is judged

1. USE runs the chunk's model through the real shell with the plugin. The shell command `tla out` writes the spec. For each state, the script builds the state with `!new`, `!c.n :=`, `!c.b :=` and `!insert`, calls `!c.op<k>()`, reads `c.n`, `c.b`, the number of `D` objects and the link, and calls `reset`. A precondition that is false or undefined is not called: the case counts as refused.
2. TLC runs a wrapper module that extends the generated module. Its initial states are the USE states of the case, and its next-state relation is the generated action `C_op<k>` taken once. TLC dumps its graph. The successors of each initial state come from the dump.
3. The two sides must agree:
   - USE ends in state `s'`: TLC's successors of that state are exactly `{s'}`.
   - The call is refused by its precondition: TLC has no successor.
   - A USE assert fails: TLC stops with an `Assert` error whose text holds the same condition. Each such case runs as its own TLC run.
   - Any other USE error, such as an `insert` with an undefined end: TLC must have no successor. A successor is a finding. An `Assert` is a finding too, whatever its message, except the pool-is-full `Assert` below (#241). On the full scope, no error case meets a TLC `Assert`, so the rule fails no case of the real jar.
   - USE creates a second `D` or links two `D` objects: the pool of `D` holds one object, so TLC must stop with the pool-is-full `Assert`. This is the documented bound of the plugin. The check counts it as agreement.

## How the CI selects chunks

`ci.sh <USE home> <plugin jar> <tla2tools.jar> <work dir>` exits 2 with `missing input: <path>` when the USE home, the plugin jar or `tla2tools.jar` is absent. In CI, `TlaPluginSkillsIT` of `plugins/TlaPlugin/checks` runs it under Failsafe. `ci.sh` runs `steps_check.py` with `--always 40` and a store of digests. A chunk is 20 bodies that share one generated module.

1. USE runs every chunk, as in step 1 of "How a case is judged". For the 14 chunks of the scope, this takes about 15 seconds on 4 cores.
2. The script computes the chunk's digest from every input of the chunk's verdicts:
   - every file that the plugin wrote to `out/`, which holds `K<k>.tla` and `K<k>.cfg`;
   - the USE results that the script parsed, and the chunk's bodies;
   - `steps_check.py`, the Python version, `tla2tools.jar` with any `CommunityModules.jar` or `CommunityModules-deps.jar` beside it, and the output of `java -version`.
3. The chunks of the first 40 bodies go to TLC on every run, so that a run never judges 0 cases.
4. Any other chunk goes to TLC only when its digest is not in the store. The store is `$STEPS_STORE`, by default `~/.cache/tla-plugin-steps/passed.txt`. With no store, every chunk goes to TLC.
5. The script adds the digest of each chunk that passed to the store.

The run prints one line per chunk, with its digest and the reason why the chunk went to TLC or not. Then it prints the number of skipped cases.

A skip is safe because a chunk's verdicts depend on nothing outside its digest. TLC reads `K<k>.tla`, `J.tla`, `J.cfg` and the standard modules in its own jar. The script writes `J.tla` and `J.cfg` from digested inputs only. A change to the plugin, USE, the judge, TLC or the JVM that alters a digested input changes the digest. A change that alters none of them cannot change a verdict. A refactoring that leaves the emitted text unchanged, such as the rename of a Java method, leaves every digest unchanged. The run then sends only the first 40 bodies to TLC. When you make TLC read another file, add that file to `chunk_digest` or `judge_identity`.

The `maven` job of `.github/workflows/pr.yml` restores the store from the last passing run of the branch, or else of the base branch. It saves the store when the job passes. `.github/workflows/full.yml` calls that job after each push to `TLA+`, and its nightly run judges every chunk without the store. The push to `TLA+` that merges a pull request cannot read the pull request's store, so that push sends the changed chunks to TLC again.

## Findings of the real plugin

At commit `cc4112e7`, the whole scope runs with no finding. An earlier version of this check found that `insert` with an undefined end, a duplicate link, or an assignment through an undefined receiver left a successor in TLC where USE fails. Commit `f9ed363e` fixed that.

When the pool of `D` is already full, a body that creates a `D` and then fails its own `assert` stops TLC with the pool-is-full `Assert` before it reaches the `assert`. USE fails with its own assert text. Both sides refuse the call with an explicit message and give no successor, so the check counts them as agreeing, as it does for a second `D` that USE keeps.

## The broken variants

The skill's broken variant is `else`. It is an emitter whose `if` lowering always takes the else branch. The module parses and TLC runs, so only the comparison of USE states with TLC successors can catch it.

```sh
.claude/skills/verify-tla-plugin-steps/make-broken-jar.sh <USE home> <plugin jar> <broken jar> else
python3 -I .claude/skills/verify-tla-plugin-steps/steps_check.py <USE home> <broken jar> <tla2tools.jar> --limit 40
```

Measured with `--limit 40`, the check exits 1 with `FAIL 46 findings in 8 bodies`. None of them is "TLC did not run". Two examples:

- `op32 [if self.b then self.n := self.n + 1 else assert self.b end]`, state `(0, 'T', 0, 0)`: USE ends in `(1, 'T', 0, 0)`, TLC gives `(0, 'T', 0, 0)`.
- `op34 [if self.b then self.n := self.n + 1 else d := new D end]`, state `(0, 'T', 0, 0)`: USE ends in `(1, 'T', 0, 0)`, TLC gives `(0, 'T', 1, 0)`.

The second variant, `unchanged`, is an emitter that drops `UNCHANGED`. TLC cannot parse the generated spec of that jar. The check stops a chunk at its first parse failure and names the action that holds the position of the error (#177). Measured with `--limit 40`, it prints `FAIL 2 findings in 2 bodies`: `op16 [assert self.b]` and `op20 [assert self.n < 2]`, each with the line and column of the parse error. SANY reports only the first error of a module, so a chunk names one body. The variant shows that the check notices a module that does not parse. It does not show that the comparison works.

```sh
.claude/skills/verify-tla-plugin-steps/make-broken-jar.sh <USE home> <plugin jar> <broken jar> unchanged
```

The third variant, `assertmsg`, is an emitter whose guard on an undefined value stops TLC with an `Assert` of its own, `a different message`, where USE fails with an error and the correct spec has no successor (#241). Measured with `--limit 40`, the check prints `FAIL 90 findings in 4 bodies`, each `USE fails with an error (...), TLC stops with Assert 'a different message'`. The check before the change printed `PASS 672 cases` on the same jar. The real jar passes `--limit 40` with 672 cases.

```sh
.claude/skills/verify-tla-plugin-steps/make-broken-jar.sh <USE home> <plugin jar> <broken jar> assertmsg
```

The script patches `Emitter.java` in a scratch folder and replaces the class in a copy of the jar. The checkout stays unchanged. It prints a message when the line it breaks has moved. Update the script then.

## Read a failure

- `USE ends in ..., TLC gives ...`: the generated step reaches another state than the call. Read the body in the finding and the generated action in the kept chunk folder.
- `USE fails ..., TLC gives ...`: the spec continues where USE refuses.
- `assert text differs`: the two messages name different conditions.
- `TLC cannot parse the generated action C_op<i> at line N, column M`: the action of that body is not valid TLA+. Read line N of the kept `K<k>.tla`.
- `TLC did not run`: TLC failed for another reason, such as a variable left unspecified.
- `USE fails with an error (...), TLC stops with Assert '...'`: the generated spec stops on an `Assert` where only a missing successor is right.
- `USE transcript lacks N states`: the USE run stopped early. Read the transcript in the kept folder.

A tuple is `(n, b, number of D objects, link)`, with `U` for undefined, `T` and `F` for the Boolean, and `1` for the link of `C_1` to `D_1`.

## Not covered

- Calls between operations, loops, labels, `output` statements and processes are outside this skill's scope. `verify-tla-plugin-labels` and `verify-tla-plugin-process` cover labels and processes.
- Two objects of `C`, an `Integer` outside `0..3`, `String` and `Set` values, and a `Real`.
- Whether TLC's verdicts on invariants are right. `verify-tla-plugin` covers the shell path, and the claims of the gate cover the checks.

## Coverage record

| File | Covered part |
|---|---|
| `plugins/TlaPlugin/src/main/java/org/tzi/use/tla/read/BodyLowering.java` | the lowering of each statement of the scope |
| `plugins/TlaPlugin/src/main/java/org/tzi/use/tla/read/ExprLowering.java` | the lowering of the expressions of the scope, with their undefined rule |
| `plugins/TlaPlugin/src/main/java/org/tzi/use/tla/core/Emitter.java` | the action of a call step, the continuation form of a body, `Assert`, creation, link insertion and `UNCHANGED` |
| `plugins/TlaPlugin/src/main/java/org/tzi/use/tla/core/Prelude.java` | `FirstFree`, `UOr`, `UAnd` and `UNot` |

Sync commit: `902730b8`. `613c6113` changed the covered code: the init operation stops with an `Assert` where USE refuses an assignment or a link, a parameter that the body assigns can be undefined, an equality reads the types that the model builds, and the reserved words come from SANY and TLC. The guards of a settings step keep their text. The check passes, and no broken variant was rerun. Before it, the sync commit was `7a89f5bf`. #308 to #313 (`f3f8c371`, `f8f9c34a`) and `7a89f5bf` changed the covered code. In the generated text of the bodies, the names that two branches bind now carry different numbers. The check judged all 14 chunks again with no store and printed `PASS 7524 cases`, so no broken variant was rerun. Before it, the sync commit was `bc25c217`. #305 and #299 (merged at `0df0a508`) changed the covered code. An invariant binds each of its context variables, a variable with no binding is a `PluginError`, a body keeps its declared variables, the target of `new` is a frame variable, a parameter of the init operation is refused, and an operand that the spec prints more than once is bound once in a `LET`. The bodies of this check keep their meaning. `ci.sh` with an empty store judged all 14 chunks and printed `PASS 7524 cases`. Before it, the sync commit was `64c3278a`. Round 2 of U18a (`5d8191be`) changed `StateLowering` and `Emitter`: the parameters of a settings step keep the declaration order, and a Boolean parameter with no setting ranges over `{FALSE, TRUE, Undef}` with a possibly undefined local. The models of this check have no settings step with a parameter, so the TLA+ of every case is the same text and no property changed. The check passes on this commit: the 14 targets `//prototypes/use-to-tla/ci:chunk_0` to `chunk_13` and `chunk_coverage_test` PASSED, and `steps_check.py --limit 40` printed `PASS 672 cases` in 94 s with 4 jobs. No broken variant was rerun: the steps of the model are unchanged, so the last broken variant still covers them. Before it, the sync commit was `a2db247b`. U18a changed `Emitter` and `StateLowering`. The plugin writes a settings step with a parameter as a step operator, and a Boolean parameter with no `param_<name>` setting ranges over `{TRUE, FALSE}`. The models of this check have no settings step with a parameter, so the TLA+ of every case is the same text and no property changed. The check passes on this commit: the 14 targets `//prototypes/use-to-tla/ci:chunk_0` to `chunk_13` and `chunk_coverage_test` PASSED. No broken variant was rerun: the steps of the model are unchanged, so the last broken variant still covers them. Before it, the sync commit was `4c26f9cf`. U16 round 5 changed `Emitter` only in the map of action sources, which gains one key for each step operator of a call record or process set, and `TlcRunner` outside the files this check reads. No generated line reads that map, so the steps of the model did not change. The full check, with no store, passes again on this commit: `PASS 7524 cases` (279 bodies, 14 of 14 chunks judged) in about 20 min of wall time with 4 jobs. No broken variant was rerun, because the steps are unchanged. Before it, the sync commit was `1dadbe8d`. U16 round 3 changed `Emitter` only in the map of action sources, which gains the keys `<action>_next`. No generated line reads that map, so the steps of the model did not change. The full check, with no store, passes again on this commit: `PASS 7524 cases` in about 25 min of wall time with 3 jobs. Earlier sync: U16 (the slice) changed `Emitter`, `StateLowering`, `CheckPlanner`, `TlcRunner` and `Reporter`. The full check, with no store, passes on the new jar: `PASS 7524 cases` in 21 min of wall time on 4 cores. The `Emitter` now names each action `<base>_next` and adds a spec comment, and the check reads the successors of the action by its state variables, so the steps it judges did not change. The use-mode rule for an unchanged model of steps applies: no broken variant was rerun. Before it, the sync commit was `91ebaa76`. This commit only drops comments from the covered files, so the check was not rerun on it. The sync commit before it was `57755125`. U15 (`57755125`) gave each outcome of `tla` its own exit status and a verdict file. The `Emitter` now records the action names of `Next` for the verdict file and the scope line. The check reads the generated spec and TLC's verdicts, not the exit status of the shell. The spec text that the check judges did not change, and the check passed on the U15 jar: PASS 7524 cases. Before it, the sync commit was `cef14962`, which changes only comments in the covered files, after `983ba30a`, at which the skill was rerun. U14 adds `leftAlone` to `StateLowering` and the undefined-collection rule of a quantifier to `Emitter`. The scope of this skill holds no quantifier, so the lowering of assignment, `if`, `assert`, creation and link insertion means what it meant. The full scope passes on the U14 jar with 279 bodies and 7524 cases (measured). The judge changed in the same unit: an error case agrees only with no successor or the pool bound, and a parse failure names its action. To see whether the covered code changed since the sync commit, run this command.

```sh
git diff <sync commit> -- plugins/TlaPlugin/src/main/java/org/tzi/use/tla/read/BodyLowering.java plugins/TlaPlugin/src/main/java/org/tzi/use/tla/read/ExprLowering.java plugins/TlaPlugin/src/main/java/org/tzi/use/tla/core/Emitter.java plugins/TlaPlugin/src/main/java/org/tzi/use/tla/core/Prelude.java
```

When it shows a change, read the change, run the check, and extend the scope if the change adds a construct. Move the sync commit after the check passes, or after every finding is known, on the new commit.
