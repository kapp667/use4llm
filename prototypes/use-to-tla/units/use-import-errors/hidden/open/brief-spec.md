# Spec task: a model whose import has a compile error does not load (issue 335)

Role brief, read it first: `.claude/skills/use-mode/briefs/brief-spec-use.md` in the worktree. This file wins where they differ.

- S = $SCRATCH. <worktree> = S/im/wt-spec (detached at a fresh origin/TLA+). <evidence> = S/im/evidence. <n> = 335, so the files are spec-335.md and fix-335.diff. Work folder: S/im/work-spec.
- The issue text is in S/ua/issue1.md.
- `bazel` is on the PATH, with a shared disk cache. 4 cores, shared with two other agents: at most 2 USE processes together and one bazel at a time.
- To start from: S/ua/evidence/shell holds small import models (imptype.use, imp.use, imp2.use, imp3.use, cyc.use and their targets). S/ua/evidence/kinds/Corpus.java compiles a list of models and prints one line per model, with a hash of the messages. Its result on 959 models is in corpus-B.txt. Copy what you need into your own folder.

## Goal

Every tool of this fork is never wrong in silence. It gives the right answer, or it refuses with an explicit message. Today a model that imports a broken file loads without the imported elements, with status 0, and with no output under -q. Each later verdict is then about another model.

## The decision, already made

- Chosen: a model whose import has a compile error does not load. USE prints the error with the imported file and its position. It exits as it does for a compile error in the main file, under -q too.
- Rejected: load without the elements and warn. A script does not read warnings, and each later verdict is about another model.

Write both in the spec, with these reasons. If a measurement contradicts the choice, stop and report it.

## Settle by measurement

- The root cause, by file, method and line. `ASTImportStatement.resolveAndImport` returns when the imported model is null. Look for the other ways an import can lose something without an error, in `resolveAndImport`, `ASTModel`, `USECompiler.compileImportedSpecification`, `ImportContext` and the callers.
- Whether the importing model gets an error of its own that names the import and its position, or only the error of the imported file. Prefer the smallest change that lets the reader find the fault. State the exact text and the order of the lines.
- Nested imports (A imports B, B imports C, C is broken), two imports of the same broken file (each error is printed twice today), a missing file, a path that is a folder, a syntax error against a semantic error, a circular import of two and of three files, a file that imports itself, a named element that does not exist, and a wildcard import.
- A model with working imports loads as before, with a diamond (A imports B and C, both import D) and with an imported file that gives only a warning.
- The cycle check: `addModelBeingCompiled` stores a URI and `removeModelBeingCompiled` gets a path. Find out whether that gives a wrong cycle error or hides one. Fix it only if the required behavior needs it.
- Every command that loads a model after the start: `open`, `reload` if it exists, `constraints -load`, and the GUI's load path if it calls the same compiler. State what happens to the model that was loaded before.
- The exit status of each case, with and without -q.
- Callers of USECompiler outside the shell, such as the plugins, that could depend on the lenient result.

## Blast radius

Read the pstack skill `blast-radius` and follow it. Write `<evidence>/blast-radius-335.md` with:

- each tracked model that imports, wherever it is in the repository, models written inside Java, Python and shell tests included;
- each of those whose import fails today. Its result changes with this fix. Give the cause for each: an error in the model, or a defect of the import itself, with the message that USE prints;
- the comparison of every tracked .use file, base against the tried fix, with each line that differs;
- the tests, journeys and model-status baselines that name a model whose result changes (search for model_status and the oracle files under ci/).

If a defect of the import makes a valid model fail, say so first in your report. The fix would then refuse a valid model, and the lead must know before the tests are written.

## Tried diff and checks

Try the fix in a scratch copy under your work folder and save it as fix-335.diff. Run `bazel test //use-core:unit //use-gui:it_ShellIT` on it, and then `bazel test //plugins/TlaPlugin:it`. Rerun alone any target that times out. Keep the line endings.

If you can, stay out of these files, which other branches change: ASTExpression.java, ASTOperationExpression.java, uml/ocl/expr/*, Shell.java, ShellIT.java, use-core/BUILD.bazel, MSystem.java, ExpObjOp.java, MObjectOperationCallStatement.java, USEBase.gpart, BaseParser.java, ASTAssociationClass.java. If you cannot, say why.

Shell pairs for the test writer: t280 to t284.

Also write `<evidence>/hidden/live-check.sh <USE home> <work dir>`. It prints one line per claim, `PASS <id>` or `FAIL <id> <what differs>`. Its models and names differ from those in the spec, and it includes cases that must stay valid. It has a header line `# Public journey: .claude/skills/verify-use/journeys/<name>`. It takes about a minute at most and deletes nothing outside its work folder. Show it FAIL on the base for the right reason and PASS on the scratch copy. The spec must not mention this folder.

Name in the spec the promise for the formal check, its scope (import graphs of up to three files, each file valid or broken, every edge set) and the broken variants that must fail.

At the end, remove the scratch copy and shut down its Bazel server. Commit nothing, push nothing, post nothing on GitHub. The spec holds no local path.

Return at most 450 words: the models whose result changes with the cause of each, the claims in one line each, the exact messages, the root cause with its proof, the files of the diff, the targets run with results, and each defect found and not fixed.
