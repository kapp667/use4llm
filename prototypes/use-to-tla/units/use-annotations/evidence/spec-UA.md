# UA: USE refuses a repeated annotation name or key

Goal: every tool of this fork is never wrong in silence. It gives the right answer, or it refuses with an explicit message. No annotation and no key that the modeller wrote is lost without a message.

Base: commit 8c08008 of `TLA+`. Files named below are next to this spec. "Measured" means that the output comes from a run on the base or on a copy with the tried fix, `fix-UA.diff`.

## 1. Behavior today

An annotation is `@name(key="value", ...)`. It stands before the element that it describes.

Measured on the base:

| Model | What the modeller wrote | What USE keeps |
| --- | --- | --- |
| `repro/dup2.use` | `@tla() @tla(property="eventually")` on a query | `@tla()`. `tla -check` with `-q` exits with status 0 and never checks the property |
| `repro/dup.use` | The same two in the other order | `@tla(property="eventually")`. Status 13, property violated |
| `repro/dupkey.use` | `@tla(property="eventually", property="always")` | `property="always"`. Status 12. `eventually` is never checked |
| `repro/good.use` | `@tla(property="eventually")` once | The annotation. Status 13, property violated |
| `kinds/kinds.use` | `@A(k="assocclass")` before `associationclass AC` | Nothing. `info model` prints the association class without its annotation |

USE prints no message in any of these cases.

`kinds/kinds.use` puts one annotation at each of the 27 places where the grammar accepts one. `kinds/base.txt` lists what the model holds. Two annotations are missing:

- The annotation of the association class. This unit fixes it (claim 7).
- The annotation of an invariant inside a signal. USE drops the whole invariant, not only its annotation. See section 5.

The grammar accepts no annotation on a state machine, a state, a transition, a constant, an assumption, `refines`, a parameter or an `existential inv`. USE refuses one there with a syntax error, so nothing is lost.

## 2. Behavior required

The two messages are exact. `<file>` is the name that USE prints in its other compile errors. `<line>` starts at 1 and `<column>` starts at 0. Both give the position of the repeated identifier, not of the `@`.

```
<file>:<line>:<column>: Annotation `@<name>' is repeated. An element takes each annotation once.
<file>:<line>:<column>: Key `<key>' is repeated in annotation `@<name>'. An annotation takes each key once.
```

### Refused

1. **Repeated name.** This model, compiled as `name.use`, gives no model and exactly these two lines. The first `@view` gives no error, and each later one gives one error. `@doc()` gives none.
	```
	model Name
	@view(colour="red") @view(colour="blue") @doc() @view()
	class Lamp
	attributes
	  lit : Boolean
	end
	```
	```
	name.use:2:21: Annotation `@view' is repeated. An element takes each annotation once.
	name.use:2:49: Annotation `@view' is repeated. An element takes each annotation once.
	```
2. **Repeated key.** This model, compiled as `key.use`, gives no model and exactly one line.
	```
	model Key
	class Lamp
	attributes
	  @view(colour="red", size="2", colour="red")
	  lit : Boolean
	end
	```
	```
	key.use:4:32: Key `colour' is repeated in annotation `@view'. An annotation takes each key once.
	```
	The two values are equal here. USE refuses equal and different values alike. It also refuses two copies of the same annotation, such as `@tla(a="1") @tla(a="1")`.
3. **Every kind of element.** Claims 1 and 2 hold at each of the 27 places of `kinds/kinds.use`. `kinds/kinds-repeat.use` repeats `@A` at each place, with another annotation between the two copies, and gives 27 errors. `kinds/kinds-repeatkey.use` repeats the key `k` at each place and gives 27 errors. The kinds are: the model, an enumeration, a data type, its operation and its invariant, a signal, its attribute and its invariant, a class, its attribute, operation and invariant, an association class, its attribute, operation and invariant, an association, an end of an association and of an association class, an invariant in a `context`, and a precondition and a postcondition, both under an operation and in a `context`.
4. **Exit status.** `use -nogui -nr name.use script.cmd` runs no command of the script and exits with status 1. With `-q` the status is also 1. With `-q` USE prints no compile error, this one included. That is the behavior of every compile error today, and this unit does not change it.
5. **`open` in a running shell.** After `!create a : Lamp` on a valid model, `open name.use` prints the two errors, with the absolute path as `<file>`. The model that was loaded stays loaded, and `?a.isUndefined()` still gives `-> false : Boolean`. A `-q` run of that script exits with status 2. A model with an unknown attribute type behaves the same today.
6. **`constraints -load`.** With a file `inv.txt` that holds `context Lamp` and, on line 2, `  @view(a="1") @view(a="2") inv extra: true`, the command `constraints -load inv.txt` prints ``inv.txt:2:16: Annotation `@view' is repeated. An element takes each annotation once.`` The command `constraints -loaded` then prints `(no loaded invariants)`.

### Kept

7. **Association class.** The annotations before `associationclass AC` are in the model. `info model` prints them before `associationclass AC`, and `getAnnotation("A")` returns the annotation, both on the class and on the association that the model gives for `AC`. This claim fails on the base.
8. **Different names.** `@view(colour="red") @Doc(text="a") @doc(text="a")` on one element compiles, and the model holds three annotations. USE compares names with case. It compares keys with case too, so `@view(colour="red", Colour="blue")` keeps two keys.
9. **Other elements.** The same annotation on two attributes of one class, or on a class and on its attribute, compiles and stays on each of them. The same key in two annotations of one element compiles.
10. **Empty annotation.** `@doc()` compiles and stays in the model with no key.
11. **Printed models.** The output of `info model` for a model with annotations compiles, and it gives the same annotations. `shell/valid.use` covers claims 7 to 11.
12. **Existing models.** Each of the 959 `.use` files tracked by the repository compiles or fails as before, with the same messages.

### What changes in the TLA+ plugin

`repro/dup.use`, `repro/dup2.use` and `repro/dupkey.use` do not load, and a `-q` run of `tla -check` on them exits with status 1. `repro/good.use` still exits with status 13.

Claim 7 makes the plugin read `@tla` on an association class. For `@tla(objects="1")` the plugin said nothing about the key and exited with status 3 (`PARTIAL_PASS`). It now refuses with ``SETTING_WRONG_ELEMENT L: @tla key 'objects' is not allowed on an association; it belongs on a class`` and status 4. No model of the repository has an annotation on an association class.

### The form chosen, and the forms rejected

- Chosen: USE refuses the repeat at compile time, with its position.
- Rejected: keep one copy and print a warning. A script does not read warnings, so the setting is still lost.
- Rejected: merge the keys of the copies. Two values of one key still conflict, and USE would have to pick one.

### Why the change is safe for existing models

One fact makes it safe: no model of the repository repeats a name on one element, or a key in one annotation. The compiler with the tried fix read all 959 tracked `.use` files and gave the same results and messages as the base. The test suites of USE and the TLA+ plugin compile the models written inside tests.

## 3. Root cause

**Repeats.** The parser keeps every annotation and every key. The loss comes later:

- `USEBase.gpart`, rule `annotationSet`, puts `ASTAnnotation` objects in a `HashSet`. `ASTAnnotation` defines no `equals`, so both copies stay in the set. Their order is the order of their identity hash codes, not the order of the text.
- `MModelElementImpl.addAnnotation` puts each annotation in a map by name. The last one added replaces the others.
- Rule `annotationValues` puts the keys in a `HashMap<Token, Token>`, also ordered by identity. `ASTAnnotation.gen` puts them in a map by text. The last one replaces the others.

So the copy that stays depends on hash codes that the JVM chooses. Proof: `repro/order.use` was compiled six times on the base and only the JVM flag `-XX:hashCode` changed.

| `-XX:hashCode` | `@tla() @tla(property="eventually")` keeps | `property="eventually", property="always"` keeps |
| --- | --- | --- |
| 0 | `@tla()` | `eventually` |
| 1, 2, 3 | `@tla(property="eventually")` | `always` |
| 4, 5 (5 is the default) | `@tla()` | `always` |

**Association class.** `ASTAssociationClass.genEmptyAssocClass` creates the `MAssociationClass` and never calls `genAnnotations`. The methods for the other kinds call it, for example `ASTClass.genEmptyClass`.

`ASTModel` calls `genAnnotations` at two lines, in `gen` and in `genImported`. A model goes through one of the two, so no annotation is generated twice.

## 4. Smallest fix

`fix-UA.diff` changes three files and keeps their LF line endings.

1. In `USEBase.gpart`, the rule `annotation` receives the names already read on this element, and the rule `annotationValue` receives the keys already read in this annotation. Each rule reports an error when its identifier is already there.
2. In `BaseParser`, a new method reports an error at a token, in the form `line:column: message`. `ParseErrorHandler` adds the file name.
3. In `ASTAssociationClass.genEmptyAssocClass`, add the missing call to `genAnnotations`.

The check is in the parser, not in `genAnnotations`. There it covers every kind, also a kind whose AST class forgets `genAnnotations`, and it covers `constraints -load`. It needs no change in the 12 places that call `genAnnotations`. One effect follows: USE reports the repeats first, and reports errors such as an unknown type only after the repeats are gone. A syntax error works the same way.

Tests to copy:

- `use-core/src/test/java/org/tzi/use/parser/USECompilerTest.java`, with the pairs `tNN.use` and `tNN.fail` in `use-core/src/test/resources/org/tzi/use/parser`. Use it for claims 1, 2, 3 and 8 to 10. Raise the constant `EXPECTED` by the number of new `.use` files.
- `use-core/src/test/java/org/tzi/use/uml/mm/MAssociationClassTest.java` for claim 7, and for the annotations of data types and signals, which `info model` does not print.
- The pair `t263.use` and `t263.in` of `ShellIT` for claims 6, 7 and 11.
- A journey `annotation-repeated` in `.claude/skills/verify-use/journeys`, copied from `load-error`, for claims 4 and 5.

### Formal check

Promise: USE accepts a model exactly when no element repeats an annotation name and no annotation repeats a key. When it refuses, it prints one error for each repeat, at its position. When it accepts, the model holds exactly the annotations that were written.

Scope: each of the 27 places of `kinds/kinds.use`. At each place, every list of up to three annotations over two names that differ only in case, and every annotation of up to three keys over two keys that differ only in case. That is 15 lists of names and 15 lists of keys for each place, so 810 models. One shell reads them all with `open`. `info model` shows what the model holds, except for data types and signals, which it does not print. For those, and for the invariant of a signal, the check covers only accept or refuse and the errors.

Broken variants that must fail:

- The parser compares a name only with the annotation just before it. `@A() @a() @A()` is then accepted.
- `ASTAssociationClass` does not call `genAnnotations`. An accepted annotation is then missing.

## 5. Found, not fixed

- A model that imports a file with a compile error loads without the imported elements, and the exit status is 0. With `-q` it prints nothing at all. `ASTImportStatement.resolveAndImport` returns when the imported model is null and reports no error to the importer. It happens today for any compile error in the imported file (`shell/imptype.use`). After this unit it also happens for a repeated annotation there (`shell/imp.use`). Before, that import succeeded with one annotation lost.
- When two imports reach the same file with an error, USE compiles the file twice and prints each error twice (`shell/imp2.use`).
- USE drops the invariant of a signal without a message. `ASTSignal.addInvariantClause` stores it and nothing reads it. `inv broken: self.noSuchAttribute = 1` in a signal compiles (`shell/sig.use`).
- `info model` prints neither data types nor signals (`MMPrintVisitor.visitModel`), so their annotations are not visible there.
- With `-q`, USE prints no compile error. Only the exit status, 1 or 2, shows the refusal.
