# Spec: USE refuses a repeated annotation or key

This is a change to USE's parser. It takes the three roles of a USE change. The tried diff is `fix-use-duplicate-annotation.diff`.

## 1. Behavior today (measured)

| Model | Result |
| --- | --- |
| `@tla(property="eventually") @tla()` on one operation | Compiles. One of the two survives, and which one can change with the order and the run. The TLA+ plugin then passes with status 0 where the first annotation alone gives 13 |
| `@tla(property="always", property="eventually")` | Compiles. One value survives |
| `@tla(step="call")` on an association class | Compiles. The annotation is lost |

The repro models are `repro/dup.use`, `repro/dup2.use` and `repro/dupkey.use`.

## 2. Behavior required

- D-1. The second annotation of a name on one element is a compile error at its name: `dup.use:12:31: Annotation `@tla' is given twice for the same element. Write its values in one annotation.` The model does not load, and a `-q` run exits 1. The rule covers the model, classes, data types, signals, enumerations, attributes, operations, associations, association ends, association classes, pre- and postconditions and invariants.
- D-2. The second key of a name in one annotation is a compile error at the key: `dupkey.use:12:30: Key `property' is given twice in the annotation `@tla'.`
- D-3. The annotations of an association class are in the model.
- D-4 (keep working). `@Monitor() @tla(...)` on one element, and one annotation with several distinct keys, compile as before.

Broken variants: the set of names is dropped (D-1), the result of `put` is ignored (D-2), the call in `genEmptyAssocClass` is dropped (D-3).

## 3. Root cause (read)

- `USEBase.gpart`, rule `annotationSet`: the annotations go into a `HashSet`, so their order is lost. Rule `annotationValues` does the same with a `HashMap` keyed by token.
- `parser/use/ASTAnnotatable.java`, `genAnnotations` (line 40), calls `MModelElementImpl.addAnnotation` (line 128), which puts by name. The last one wins.
- `parser/use/ASTAnnotation.java`, `gen`: puts each value by the text of its key. The last one wins.
- `parser/use/ASTAssociationClass.java`, `genEmptyAssocClass` (lines 58 to 71), never calls `genAnnotations`. `ASTClass.genEmptyClass` does.

## 4. Smallest change

- `LinkedHashSet` and `LinkedHashMap` in the two grammar rules, so the second one is the second in the text.
- `genAnnotations` and `gen` take the `Context` and report through `ctx.reportError`. The twelve callers pass their context.
- One call to `genAnnotations` in `genEmptyAssocClass`.

Measured on the tried diff: `//use-core:unit` and `//use-gui:it_ShellIT` pass, 54 targets. The 381 `.use` files of the repository that hold an `@` give the same outcome of `tla` as before. No repository model has a repeated annotation or key, so the error breaks none.

## 5. Tests to add

- Parser test pairs `.use` and `.fail` in `use-core/src/test/resources/org/tzi/use/parser/`: one for D-1 on an operation, one for D-1 on the model, one for D-2.
- A unit test in `use-core` that compiles an association class with an annotation and reads it with `getAllAnnotations()` (D-3), and an operation with two annotations of different names (D-4).

After D-3, the TLA+ plugin sees the annotation of an association class twice, as a class and as an association, and refuses a setting there once per walk. The class is refused with `ASSOCIATION_CLASS` anyway.
