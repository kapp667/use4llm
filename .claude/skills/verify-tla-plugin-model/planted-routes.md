# Planted routes: the guard rules refuse three ways around the self-model

This page is a how-to for a reader with no other context. It shows that the plugin's gate refuses code that goes around the architecture the self-model states. You plant three bad pieces of code in a copy of the plugin, run the gate on the copy, and read one failure line for each.

The plugin is the Java code under `plugins/TlaPlugin/`. Its design is the USE model `plugins/TlaPlugin/model/tla-plugin.use`, which names the components `shell`, `read`, `core`, `store`, `tlc` and `api`. The gate is `plugins/TlaPlugin/gate.sh`. Its rules read tables that the build generates from that model, so the code cannot drift from the model without a failure.

## What you need

- Java 21 and a JDK, `git`, and network access to Maven Central and to github.com (the gate downloads its jars once).
- A USE home of the fork's `TLA+` build, which holds `lib/use-gui.jar`.
- The pinned `tla2tools.jar`.
- A checkout of this repository, called `<repo>` below, and an empty folder, called `<work>`.

## The three routes

| Route | Planted code | Gate step that fails |
| --- | --- | --- |
| 1 | A class `CoreWritesFile` in `core` that calls `Files.writeString`. The core must have no effect on the world | `junit` |
| 5 | A public nested class `Raw` in the port `SpecWriter` that no port signature names. A port must expose only what its signature table lists | `junit` |
| 8 | A class `DropsResult` in `core` that calls `TlaGenerator.generate(null);` and drops the result. A result of a plugin method must be used | `main-compile` |

The gate stops at its first failing step, and `main-compile` runs before `junit`. So you plant routes 1 and 5 together in one copy, and route 8 alone in another.

## Steps

1. Copy the plugin twice, without history.

	```sh
	cd <repo>
	for copy in route15 route8; do
		mkdir -p <work>/$copy
		git ls-files TlaPlugin ci p2p/tla-plugin | tar -T - -cf - | tar -x -C <work>/$copy
	done
	```

2. Plant routes 1 and 5 in `<work>/route15`. Create `plugins/TlaPlugin/src/main/java/org/tzi/use/tla/core/CoreWritesFile.java` in that copy with this content.

	```java
	package org.tzi.use.tla.core;

	import java.io.IOException;
	import java.nio.file.Files;
	import java.nio.file.Path;

	public final class CoreWritesFile {
		public void write(Path path) throws IOException {
			Files.writeString(path, "x");
		}
	}
	```

	Then add a public nested class to the port `store.SpecWriter`. In `plugins/TlaPlugin/src/main/java/org/tzi/use/tla/store/SpecWriter.java` of the copy, put these two lines right after the line `public final class SpecWriter {`.

	```java
		public static final class Raw {
		}
	```

3. Plant route 8 in `<work>/route8`. Create `plugins/TlaPlugin/src/main/java/org/tzi/use/tla/core/DropsResult.java` in that copy with this content.

	```java
	package org.tzi.use.tla.core;

	public final class DropsResult {
		public void run() {
			TlaGenerator.generate(null);
		}
	}
	```

4. Run the gate on each copy. Give both runs the same `<work>/gate` folder, so the jars download once. Each run exits 1.

	```sh
	<work>/route8/plugins/TlaPlugin/gate.sh <USE home> <tla2tools.jar> <work>/gate
	<work>/route15/plugins/TlaPlugin/gate.sh <USE home> <tla2tools.jar> <work>/gate
	```

## What you see

Each run ends at the step named in the table, so the gate never prints the claims line.

- Route 8. The `main-compile` step prints one Error Prone error that names the rule `CheckReturnValue` and the class file `DropsResult.java`, then `gate: main-compile FAILED`.
- Routes 1 and 5. The `junit` step prints a list of failed tests, then `gate: junit FAILED`. In the failure messages you find these lines, each naming its rule and its class.
	- Route 1, rule R7a: `violation R7a core: Method <org.tzi.use.tla.core.CoreWritesFile.write(...)> calls method <java.nio.file.Files.writeString(...)>`. Rule R8 also names `CoreWritesFile`, because no port or entry lists that public class.
	- Route 5, rule R8: `violation R8: Class <org.tzi.use.tla.store.SpecWriter$Raw> is public, and no port or entry names it`.
	- Route 5, rule R9: `extra org.tzi.use.tla.store.SpecWriter: public nested class org.tzi.use.tla.store.SpecWriter$Raw`.

If a run exits 0, or fails at another step, or prints a failure that lacks the rule or the class, a guard rule has lost its power. Report it. Do not change the expected lines to make the run pass.

## Run it with no agent

`planted-routes.sh <USE home> <tla2tools.jar> <work>` does steps 1 to 4 and compares each run with the lines above. It prints `PASS <route>` for each route, or `FAIL <route>` with the lines it expected, and exits 1 on a failure. `ci.sh` of this skill runs it after `check.py`.
