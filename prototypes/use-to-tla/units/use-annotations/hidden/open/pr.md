## Why

Every tool of this fork is never wrong in silence. USE lost an annotation without a message when a model repeated its name on one element, or repeated a key in it. With `@tla() @tla(property="eventually")` on a query, `tla -check` ended with `pass` and never checked the property. The copy that survived depended on the hash codes of the JVM.

## Decision and reasons

- **USE refuses the repeat when it compiles the model**, with one error for each repeat, at its position.
- **Rejected: keep one copy and warn.** A script does not read warnings, so the setting is still lost.
- **Rejected: merge the keys of the copies.** Two values of one key still conflict.
- **The check is in the parser.** There it covers each of the 27 places where the grammar accepts an annotation, and `constraints -load`.

## What changed

- `USEBase.gpart`, `BaseParser.java`: the two checks and their messages.
- `ASTAssociationClass.java`: a missing call. The annotations of an association class never reached the model.
- Tests: `USECompilerTest`, `MAssociationClassTest`, and the shell pairs `t275` to `t277`.

```
name.use:2:21: Annotation `@view' is repeated. An element takes each annotation once.
key.use:4:32: Key `colour' is repeated in annotation `@view'. An annotation takes each key once.
```

One effect on the TLA+ plugin: `@tla(objects="1")` on an association class is now refused with `SETTING_WRONG_ELEMENT` (status 4). Before, nothing named the key and the run ended as a partial pass (status 3).

## Verification

- `//use-core:unit` and `//use-gui:it_ShellIT` pass. Eight of the new tests fail without the fix. The others check cases that must stay valid.
- Existing models are safe: the compiler gives the same result and messages, with and without the fix, on all 959 tracked `.use` files.
- The end-to-end checks in the real shell pass. They cover the exit status, `open` in a running shell, and `tla -check`.
- Still to come on this branch: the `verify-use` journey and a formal check of the promise.

This PR merges after the fix of #335. Until then, a repeated annotation in an imported file makes USE drop the whole file with status 0.

## Found, not fixed

- #335: a model that imports a file with a compile error loads without it.
- #336: an invariant inside a signal is dropped without a message.
- With `-q`, USE prints no compile error. The exit status is the only sign.

🤖 Generated with [Claude Code](https://claude.com/claude-code)
