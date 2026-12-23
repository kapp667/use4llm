# Spec task: USE refuses a repeated annotation name or key at compile time

Read the role brief first and follow it: `.claude/skills/use-mode/briefs/brief-spec-use.md` in the worktree. This file adds the unit. Where they differ, this file wins.

- <worktree> = $SCRATCH/ua/wt-spec (detached at origin/TLA+ 8c08008). <evidence> = $SCRATCH/ua/evidence. <n> = UA, so the files are spec-UA.md and fix-UA.diff. Work folder: $SCRATCH/ua/work-spec.
- `bazel` is on the PATH and uses a shared disk cache. TLC jar: $SCRATCH/repro/tla2tools.jar. The machine has 4 cores and another agent works on it. Run at most 2 USE processes together and one bazel at a time. There is no issue for this unit: this file replaces it.

## Goal
Every tool of this fork is never wrong in silence. It gives the right answer, or it refuses with an explicit message. No annotation and no key that the modeller wrote is lost without a message.

## What is measured
- dup2.use: `@tla() @tla(property="eventually")` on one query. `tla -check` reports pass, status 0. The property alone (good.use) gives property_violated, status 13. dup.use, the same two in the other order, gives 13.
- dupkey.use: `@tla(property="eventually", property="always")`. Only `always` is checked.
- A text scan (evidence/repro/dups.py) of the 1220 .use and .in files of the repository found no repeated name and no repeated key. It does not cover models written inside Java, Python or shell tests, documentation, or a repeat made by a merge of two declarations. Cover those, and check that the scan itself finds a planted repeat.
- Read, not proved by a run: `ASTAnnotatable` holds the annotations in a HashSet, `MModelElementImpl.addAnnotation` and `ASTAnnotation.gen` put into maps by name. Prove or refute that cause.

## The change
A repeated annotation name on one element, and a repeated key in one annotation, are compile errors, with the position of the second occurrence, in the form of USE's other semantic errors. Nothing else in USE changes: only the annotation classes, the annotation rules of USEBase.gpart if they need it, and what those need. Settle by measurement:
- Every kind of element that takes an annotation. Two cases reach the model by a second path: an association class, which is both a class and an association, and the places where `genAnnotations` runs twice (ASTModel calls it at two lines). Also check each kind where the grammar accepts an annotation and the AST or the model then drops it, such as signals, data types, state machines and pre- and postconditions. Dropping it is the same loss. Report each of those with evidence. Put it in the change only if the fix is one call to `genAnnotations` that was forgotten, and otherwise write it under "Found, not fixed".
- Names are compared with case, because USE's identifiers are.
- Two annotations with different names on one element stay valid. The same name on two elements stays valid. `@A()` with no key stays valid.
- Two copies of the same text, `@tla(a="1") @tla(a="1")`, are refused too: one rule, no exception.
- How the error is reported: one error per repeat, and the model does not load. Check the exit status of a -q run and of `open` in a running shell. Check that a model loaded before stays loaded or is unloaded, as for any other compile error.
- A model that the pretty printer (`info model`, MMPrintVisitor) prints with annotations still compiles.
Give the exact message text.

## Tried diff and checks
Try the fix in a scratch copy (`git worktree add --detach` under your work folder), run `bazel test //use-core:unit //use-gui:it_ShellIT` and `bazel test //plugins/TlaPlugin:it` on it, and save it as fix-UA.diff. Source files keep their line endings (check with `file`).
Also write `<evidence>/hidden/live-check.sh <USE home> <TlaPlugin.jar> <tla2tools.jar> <work dir>`, in the style of prototypes/use-to-tla/units/plugin-U3/hidden/live-check.sh, with a header line `# Public journey: .claude/skills/verify-use/journeys/<name>`. One line per claim: `PASS <id>` or `FAIL <id> <what differs>`. Its models and names differ from those in the spec, and it includes cases that must stay valid. It takes about a minute at most. Show it FAIL on the base for the right reason and PASS on the scratch copy. The spec must not mention this folder.
Name in the spec the promise for the formal check, its scope (element kinds, up to three annotations, up to three keys) and the broken variant that must fail.
Remove the scratch copy and shut down its Bazel server at the end. Commit nothing, push nothing, post nothing on GitHub. The spec holds no local path.

Return at most 400 words: the claims in one line each, the exact messages, the root cause with its proof, the files of the diff, the targets run with results, which models would break, and each defect found and not fixed.
