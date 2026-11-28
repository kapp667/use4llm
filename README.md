# use4llm-plugins

Plugins for [USE](https://github.com/useocl/use), the UML-based Specification Environment, maintained alongside [use4llm](https://github.com/kapp667/use4llm). This repository continues [useocl/use_plugins](https://github.com/useocl/use_plugins), whose last commit is `3cc4e61` (2021-09-30).

## Why a fork

The work centers on the ModelValidator. It searches for an object diagram that satisfies a model, or shows that none exists within given bounds. When an LLM agent or a CI job acts on that verdict, the ModelValidator must never report a model as satisfiable, or a configuration as valid, when it is not. Several paths in the original code did that, often with only a WARN or with no message at all. This fork fixes them one at a time, each with a test that fails first.

## What this fork changes

- The ModelValidator and Filmstrip plugins build against USE 7.5.
- A SAT verdict is printed only after USE's `check` accepts the state ([#148](https://github.com/kapp667/use4llm-plugins/issues/148)). An UNSAT run clears the state that an earlier run showed, so a later `check` cannot accept it ([#162](https://github.com/kapp667/use4llm-plugins/issues/162)).
- A solution that USE refuses, or whose diagram cannot be built, no longer counts as accepted. The retry that follows stops after 10 refused solutions, with an error ([#143](https://github.com/kapp667/use4llm-plugins/issues/143), [#146](https://github.com/kapp667/use4llm-plugins/issues/146), [#147](https://github.com/kapp667/use4llm-plugins/issues/147)).
- The translation to the solver keeps what it used to drop: undefined values in `closure` ([#121](https://github.com/kapp667/use4llm-plugins/issues/121)), the Bag or Sequence that `collect()` returns ([#117](https://github.com/kapp667/use4llm-plugins/issues/117)), and the multiplicity of a derived association end ([#132](https://github.com/kapp667/use4llm-plugins/issues/132)).
- Bag, Sequence and OrderedSet literals give an exact verdict or an error, instead of a WARN followed by an unchecked verdict ([#135](https://github.com/kapp667/use4llm-plugins/issues/135)).
- Reading a state keeps collection values of objects and enums, nested collections, and the given values of attributes that the solver does not handle ([#103](https://github.com/kapp667/use4llm-plugins/issues/103), [#133](https://github.com/kapp667/use4llm-plugins/issues/133)).
- `mv -vc` no longer calls an invalid configuration valid ([#68](https://github.com/kapp667/use4llm-plugins/issues/68), [#137](https://github.com/kapp667/use4llm-plugins/issues/137), [#139](https://github.com/kapp667/use4llm-plugins/issues/139), [#142](https://github.com/kapp667/use4llm-plugins/issues/142)).
- One command no longer changes the next one. `mv -invIndep` restores invariant states and log levels, and the literals of a `mv ?` query no longer bound the next search ([#134](https://github.com/kapp667/use4llm-plugins/issues/134), [#136](https://github.com/kapp667/use4llm-plugins/issues/136)).
- CI compares the OCL translation with USE's evaluator, runs the ModelValidator on two model corpora, and drives end-to-end journeys in the real USE shell ([#127](https://github.com/kapp667/use4llm-plugins/issues/127), [#174](https://github.com/kapp667/use4llm-plugins/pull/174)). The corpus check counts a SAT line followed by a refusal as an error ([#172](https://github.com/kapp667/use4llm-plugins/pull/172)).

The full list is in the [closed issues](https://github.com/kapp667/use4llm-plugins/issues?q=is%3Aissue+is%3Aclosed). The [roadmap](https://github.com/kapp667/use4llm-plugins/issues/171) orders the remaining work, starting with the bugs that can let a CI job conclude "valid" when the model is not.

## Builds

Each green build of the `develop` branch publishes the plugin jars in the [latest-develop](https://github.com/kapp667/use4llm-plugins/releases/tag/latest-develop) release. Each publish also starts a new build of the use4llm distribution, which ships this ModelValidator.

## Credits

The original plugins come from the USE team at the University of Bremen. This fork builds on their work.

## License

The changes made in this repository after `3cc4e61` are licensed under GPL-3.0-or-later. The full text is in [LICENSE](LICENSE).
`git diff 3cc4e61 HEAD` shows these changes. A file added after `3cc4e61` is covered in full.

This grant does not cover upstream or third-party code:

- useocl/use_plugins declares no license. Its authors have not licensed its files, except the few that carry their own notice, and this repository grants no rights to them.
- The jars under `*/trunk/lib` keep their own licenses.

The following files are under the Eclipse Public License 1.0, which is not compatible with the GPL:

- `XMIHandler/trunk/src/org/tzi/use/plugins/xmihandler/utils/UMLResourcesUtil.java`.
- The EMF and UML2 jars in `XMIHandler/trunk/lib`.
- `ModelValidator/trunk/lib/org.sat4j.core.jar`, the Eclipse Foundation's build of SAT4J, which the ModelValidator build puts into the plugin jar. The build from sat4j.org is offered under the LGPL 2.1 or later and would remove the conflict.
