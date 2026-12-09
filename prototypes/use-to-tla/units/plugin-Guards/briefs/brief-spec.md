# Guard unit, lot P (plugin structure): spec writer

## Goal

The production TLA+ plugin is never wrong in silence, and its Java code conforms to its USE self-model in both directions: everything the model declares exists in the code, and nothing in the code escapes the model's checks. Today an agent can add file I/O or reflection to `core`, a destructive class to `api`, hidden public members to a port, or a second shell command, and every check still passes (measured by an architecture study). This lot closes those routes with rules generated from the self-model.

You are the spec writer, the first of three roles. Your spec is the only input of the test writer and the implementer. You write no production code and no test in the worktree.

## Read first

- `p2p/tla-plugin/briefs/common.md`, then `.claude/skills/use-mode/SKILL.md`, sections "The goal" and "One bug, three roles", and `.claude/skills/use-mode/decide.md`.
- `p2p/tla-plugin/shape.md` in full, and the self-model `TlaPlugin/model/tla-plugin.use` with its generator `generate.cmd` and the generated tables.
- The architecture study: `<scratch>/../arch-study/study.md` in full, and its throwaway prototype in `<scratch>/../arch-study/proto/`. The study is the design input of this lot. Its prototype is evidence, not code to copy.
- `TlaPlugin/src/test/.../ArchitectureRules.java`, `ArchitectureTest.java`, `ModelConformanceTest.java`, and every test that hard-codes a count or a value that a generated table holds (the study and the U3 records name 6 components, 7 ports and 11 methods).
- `TlaPlugin/gate.sh` and the build flags it passes to `javac`.

## Scope

In scope, from the study's table "Rules generated from the model":

- R7 to R16: effects in the model and the generated ArchUnit allow and deny rules; the public surface rule; port members compared with `getMethods`, with no public field and no public nested class; entry classes, `useplugin.xml` and the jar entry class generated from the model; `api` kinds; `Refusal` deriving its message from its code's template; the `shell` rule on port nested types; one owner of the console; Error Prone `CheckReturnValue` on `org.tzi.use.tla`; one Checkstyle module that bans `@SuppressWarnings` in `src/main`.
- The four findings the study measured on the real code: `read.Source`, `read.Valued`, `read.NoConstants` and `shell.TlaPlugin`; `TlaCommand.checkWith` building a `Refusal` directly; `CheckPlanner.java:41` dropping the result of `emit`.
- Component tests that read the generated tables instead of copying their values.

Out of scope: R17 (one case per transition of `Run`), which stays with the unit that `plan.md` names. Record in the spec, as a model change only if it is small, the transitions the study says `Run` lacks (a refused `SpecWriter.clear`, `-check`, `InternalError`); otherwise list them under "Open questions" with your recommendation.

## What the spec holds

Write `<scratch>/spec.md`. Use tables, signatures and claims, with little prose.

1. **Data shapes first.** The model change: the classes, attributes and enumerations it adds (for example `Component.effects`, the effect-to-JDK table, `Entry`, `api.kinds`, `Refusal.template`), with the OCL invariants that keep them consistent, and the generated files each one adds or changes. Load the changed model in USE and run `check`; save the transcript.
2. **Rules.** For each rule: what it checks, the table it reads, the tool that runs it, and the build or gate step that runs that tool. A rule written as a scanner for the purpose is not allowed; use ArchUnit, reflection in a JUnit test, `javac` flags, Error Prone or Checkstyle. Pin each new jar in `TlaPlugin/libs.tsv` with its checksum, and check that it downloads through the proxy.
3. **Claims.** Each claim is one behavior a test can check, with its input and expected output. For every rule, one claim that the current code (after the four fixes) passes and one claim that a planted variant fails with a message that names the class and the rule. Use the study's routes 1 to 8 as the planted variants. A planted variant lives in test fixtures, never in `src/main`.
4. **The fixes.** For each of the four findings: the file, the method, the line, and the smallest change in plain words. Try all fixes and rules in a scratch copy, run `gate.sh` there, and save the tried diff as `<scratch>/evidence/fix-1.diff` with the gate transcript.
5. **Verification skills.** What `verify-tla-plugin-model` must add so that its formal check covers the new model elements, with a broken variant that fails.

## Limits

- `<scratch>` is `$SCRATCH/p2p/G`. Write only there. The worktree `$HOME/w-g` stays clean.
- A USE home with the fork's jars is `$SCRATCH/p2p/cache/use-home`, the pinned jars of `TlaPlugin/libs.tsv` are in `$SCRATCH/p2p/cache/libs`, and `tla2tools.jar` is in `$SCRATCH/p2p/cache/`. Copy the libs into a work folder before you run `gate.sh`.
- The spec is copied into the repository when the unit closes. Write it as a design document: no cost, no budget, no local path, no account of how agents ran, and no word about roles, worktrees or this machine. Questions for a decision go under "Open questions", with your recommendation. Do not stop for them.
- If a hook refuses a call, read what it names and retry the same tool. Never route around a hook with another tool.

## Report

Each step with its command and exit code, the claims by rule, the gate transcript on the tried diff, the measured facts that differ from the study, every gap found and not fixed in one line each, and the principles that shaped a decision.
