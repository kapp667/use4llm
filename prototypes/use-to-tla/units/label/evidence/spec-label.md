# Spec: the SOIL statement `label L: stmt`

Goal: the fork of USE gains the notation TLA+ needs. This lot adds `label L: stmt` to SOIL. A label marks a point where a later translator stage may split an operation into atomic steps. In USE the label changes nothing: a labelled operation runs as one atomic call, with the same final state as the body without labels.

Worktree: fresh `origin/develop` of kapp667/use4llm, head `be5c166`. All files named below sit next to this spec. `run.sh model.use script.cmd` runs the worktree's `use-gui/target/use-gui.jar` with `-nogui -nr` and prints `exit=<code>`. Build first with `mvn -q -B -o -pl use-core,use-gui -am package -DskipTests` (25 s, measured).

## 1. Behavior today

`labelled.use` is `plain.use` with five labels: `init`, `loop`, `write` (inside the `while`), `big` and `small` (inside the two branches of an `if`). `run.cmd` creates a `Register`, sets `n := 0`, calls `incBy(3)` and `incBy(1)`, and queries `n` after each.

Measured, `bash run.sh labelled.use run.cmd` (full output in `today-labelled.out`):

```
labelled.use:line 10:10 missing 'end' at 'init'
labelled.use:line 10:14 mismatched input ':' expecting (
labelled.use:line 11:6 no viable alternative at input ':='
... (15 more parse errors)
exit=1
```

Measured, `bash run.sh plain.use run.cmd` (`today-plain.out`): `-> 103 : Integer`, then `-> 104 : Integer`, `exit=0`.

Measured, the shell, `bash run.sh plain.use shell-today.cmd` (`today-shell.out`): `!label w: r.n := 7` prints `<input>:line 1:6 missing EOF at 'w'`, and `?r.n` then gives `-> null : OclVoid`. Column 6 shows the parser took `label` as the start of an expression statement.

Measured, `label` is an ordinary identifier today: `bash run.sh keyword-as-name.use keyword-as-name.cmd` uses it as an attribute, an operation, a local variable and a shell variable, and prints `'x'`, `'x'`, `5`, `6`, `exit=0`.

Measured, printing round-trips today: `info model` on `plain.use` printed `plain-printed.use`. Loading `plain-printed.use` with `roundtrip.cmd` gives `-> 103 : Integer` and an `info model` text identical to `plain-printed.use`.

## 2. Behavior required

Each claim gives the input, the command and the expected output. "Load error" means the model fails to load, `exit=1`, and the output holds `Could not compile soil defined operation` followed by the quoted message with a `file:line:col:` prefix, the format USE uses today (measured with `compile-error-format.use`: `compile-error-format.use:9:4: Condition expression must be of Boolean type`).

C1. Same final state. `bash run.sh labelled.use run.cmd` prints `-> 103 : Integer`, then `-> 104 : Integer`, `exit=0`, the output of `plain.use` (section 1).

C2. Label inside `while` and inside both branches of `if`. Covered by C1, since `write`, `big` and `small` sit there and `103` needs the `while` to run 3 times and the `then` branch to run. A second model where only `small` exists and `incBy(1)` is called gives `-> 1 : Integer`.

C3. Atomic in USE. With `labelled.use`, the operation call stack shows one call: `!r.incBy(3)` returns before the next shell line runs, and a postcondition `post added: self.n = self.n@pre + k + (if k > 2 then 100 else 0 endif)` added to `incBy` holds for `!r.incBy(3)` (no `postcondition ... is false` line, `exit=0`). The evaluator, the call stack and `MSystem` do not change.

C4. Nested label refused. `label a: label b: self.n := 1` in a body is a load error whose message contains `` `b' `` and `cannot carry a second label`. Reason: two names for one point give the translator two program-counter values with no step between them, and nothing a user writes needs that. Refusing it costs one check in the AST node.

C5. Label with no statement refused. A body ending `label a:` before `end`, and a body holding `label a: ;`, are each a load error whose message contains `` `a' `` and `is not followed by a statement`. The grammar alone would accept both, because `singleStat` has an empty alternative (`SoilBase.gpart:70`), so the AST node checks it.

C6. Duplicate name refused. Two `label write:` in one operation body, in any positions (sequence, `while`, both branches of an `if`), are a load error whose message contains `` `write' `` and `is used twice`. The same name in two different operations, or in two classes, loads (`exit=0`). Reason: the translator uses the name as a program-counter value, so a repeat is an author error. USE reports it at load time, where the author sees it, at the cost of one set of names per compiled body.

C7. `label` stays an identifier. `bash run.sh keyword-as-name.use keyword-as-name.cmd` keeps its output from section 1: `'x'`, `'x'`, `5`, `6`, `exit=0`. Also `!label := label + 1` and `!t.label := 'y'` keep working. The label rule fires only on the three tokens `IDENT("label") IDENT COLON`, which no other statement starts with.

C8. Printing round-trips. `info model` on `labelled.use` prints each label on its own line at the indent of the statement it prefixes, followed by that statement. The body prints as:

```
    begin
      declare i : Integer, t : Integer;
      label init:
      i := 0;
      label loop:
      while (i < k) do 
        t := self.n;
        label write:
        self.n := (t + 1);
        i := (i + 1);
      end;
      if (k > 2) then
        label big:
        self.n := (self.n + 100)
      else
        label small:
        self.n := self.n
      end;
    end
```

Saving that output as a `.use` file (from `model` up to, not including, `constraints`) and loading it with `run.cmd` gives C1's output, and its own `info model` text is identical (a fixed point, as `plain.use` is today).

C9. Shell statements. With `plain.use` loaded, `!r := new Register`, `!label w: r.n := 7`, `?r.n` prints `-> 7 : Integer` with no error. `!x := 1` followed by `?x` still prints `-> 1 : Integer`.

C10. Existing ShellIT case. Pair `use-gui/src/it/resources/testfiles/shell/t092.use` + `t092.in` (a `while` in a SOIL body) still passes, and the whole ShellIT suite stays green: `mvn -B -pl use-core,use-gui verify -Dtest=NONE -Dsurefire.failIfNoSpecifiedTests=false -Dit.test=ShellIT -DfailIfNoTests=false`. `mvn -q -B -o -pl use-core test` stays green.

C11. Plugins still compile. The FilmstripTransformation plugin (`$PLUGINS/FilmstripTransformation/trunk`) implements `MStatementVisitor` in `src/org/tzi/use/plugin/filmstrip/logic/FilmstripStatementVisitor.java:48`. Measured today, from that folder, `javac -nowarn -d <out> -cp <worktree>/use-gui/target/use-gui.jar $(find src -name '*.java')` exits 0 and writes 43 classes. The same command against the fork's new jar, with the plugin source unchanged, exits 0.

C12. Filmstrip treats a labelled statement as its inner statement. `MStatementVisitor` gains `visit(MLabelledStatement s)` as a default method whose body visits the inner statement (`s.getStatement().processWithVisitor(this)`). So `FilmstripStatementVisitor`, unchanged, transforms a labelled body to exactly what it gives for the same body without labels. The labels are dropped from the filmstrip model, which is correct for USE, since the label has no effect on execution. Inferred from reading the visitor (`visit(MSequenceStatement)` at line 278 rebuilds each sub-statement through `processSubStatement`), not run.

Why a default method: the interface is implemented outside use4llm, by plugins built against the USE jar. An abstract method breaks their source build, and a plugin jar built before the change throws `AbstractMethodError` the first time it meets a labelled statement. Visiting the inner statement is the meaning USE gives a label, so the default is right for any visitor that does not care about labels. A visitor that does care, such as the later translator stage, overrides it.

Other implementors of `MStatementVisitor` in use4llm: none. A grep over the worktree finds the interface, the `processWithVisitor` method of each `M*Statement` class, and an anonymous `MStatement` subclass in `use-core/src/test/java/org/tzi/use/uml/sys/soil/MWhileStatementTest.java:66`, which overrides `processWithVisitor` and does not implement the visitor. In use4llm-plugins, `FilmstripStatementVisitor` is the only one.

### Claims that belong to the translator stage, not to USE

Left out of this lot, and USE accepts these: a label inside a `for` is refused, a `while` that holds a label must carry a label itself, the split into segments, `calls C::o N [reuse]`, and quiescent invariants. They only exist to make the split sound, and USE gives labels no meaning, so the `Split` stage checks and reports them.

## 3. Where the change goes

- Grammar, `use-core/src/main/resources/grammars/base/SoilBase.gpart`. Add an alternative to `singleStat` (lines 67-84), placed before the `(statStartingWithExpr)=>` alternative at line 71, because today that alternative takes `label` as an expression (section 1, column 6). Gate it with a semantic predicate on `input.LT(1).getText().equals("label")`, an `IDENT` as the 2nd token and `COLON` as the 3rd. Copy the predicate style of `keyUnion` and its neighbours, `use-core/src/main/resources/grammars/base/USEBase.gpart:554-582`. The new rule `labelledStat` reads `IDENT IDENT COLON singleStat` and builds the AST node. Copy the shape of `whileStat` at `SoilBase.gpart:308-318`. `COLON` and `COLON_COLON` are separate tokens (`OCLLexerRules.gpart:35-36`), so `label a::b` does not match.
- AST node, new `use-core/src/main/java/org/tzi/use/parser/soil/ast/ASTLabelledStatement.java`. It holds the start token, the name and the inner `ASTStatement`. `generateStatement()` refuses an inner `ASTEmptyStatement` (C5) and an inner `ASTLabelledStatement` (C4) with `CompilationFailedException`, generates the inner statement, and copies its assigned set and bound set into its own, as `ASTWhileStatement.generateStatement` does with `fAssignedSet` (`ASTWhileStatement.java`). Copy that file for `printTree` and `toString`.
- Duplicate names (C6). The body of one operation is compiled from `ASTStatement.generateStatement(Context, MOperation)` (`use-core/src/main/java/org/tzi/use/parser/soil/ast/ASTStatement.java:280`), called from `ASTOperation.genStatement` (`use-core/src/main/java/org/tzi/use/parser/use/ASTOperation.java:182-192`), which wraps errors in the `Could not compile soil defined operation` message. A set of label names for the body being compiled, opened there, filled by each `ASTLabelledStatement`, is one way. A shell statement is its own scope.
- Statement, new `use-core/src/main/java/org/tzi/use/uml/sys/soil/MLabelledStatement.java`, holding the name and the inner `MStatement`, with getters. Copy `MWhileStatement.java` in the same folder. `execute` returns `fStatement.execute(context, result)`. `shellCommand()` gives `label <name>: <inner shellCommand>`. `toConcreteSyntax` appends the indent, `label <name>:` and a newline, then calls the inner statement's `toConcreteSyntax` with the same indent, which gives C8's layout. `MSequenceStatement.toConcreteSyntax` (lines 172-188) adds the `;` after it. `processWithVisitor` calls `v.visit(this)`.
- Visitor, `use-core/src/main/java/org/tzi/use/uml/sys/soil/MStatementVisitor.java:46`. Add the default method of C12 after `visit(MWhileStatement)`.
- Printer, `use-core/src/main/java/org/tzi/use/uml/mm/MMPrintVisitor.java:506-517`. No change, since it calls `statement.toConcreteSyntax`.

## 4. Smallest change

Teach the SOIL grammar one more statement form, `label` followed by a name, a colon and one statement, recognised only by those three tokens so that `label` stays a free name. The parser builds a node that holds the name and the inner statement. When the operation compiles, that node refuses a missing inner statement, a second label on the same statement, and a name used twice in one body. It then becomes a statement that runs its inner statement and prints as a label line followed by the inner statement. The visitor interface gets a default method that visits the inner statement, so existing visitors and plugins compile and behave as before. Nothing in the evaluator changes.

Tests to copy: the ShellIT pair `use-gui/src/it/resources/testfiles/shell/t092.use` + `t092.in` (a SOIL body with a `while`, checked through `?` lines with `*->` expected output) for C1, C2, C7 and C9. Copy `t106.in` (an `info model` expectation) for C8. For the load errors of C4 to C6, and for C1 at unit level, copy `use-core/src/test/java/org/tzi/use/parser/soil/StatementGenerationTest.java` (`testSequenceStatement`, line 87).

## 5. Found, not fixed

- `info model` prints `1 object total in current state.` after the `constraints` heading (measured, `today-shell.out`), so its output is not a loadable model as is.
- The printer writes a `;` after the last statement of every sequence, for example `i := (i + 1);` before `end` (measured). It reparses, because `singleStat` allows an empty statement.
- A visitor that rebuilds statements, such as `FilmstripStatementVisitor`, drops labels through the default method (C12). If the translator ever runs on a filmstrip model, that plugin needs its own `visit(MLabelledStatement)`.
