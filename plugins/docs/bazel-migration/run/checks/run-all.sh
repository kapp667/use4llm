#!/usr/bin/env bash
# Runs every check that has a cheap real artifact today, each on its pass case and on its broken
# variant, and prints one line per run with the exit code it gave and the one it must give.
# Usage: run-all.sh [--maven]   (from the repository root; --maven adds the Maven-base runs, about
#   3 minutes with a warm ~/.m2). FAULTS names the folder of the planted-fault patches.
# Pass predicate: every run gives its expected exit code. Exit 0 on pass, 1 otherwise.
set -u
R=plugins/docs/bazel-migration/run; C=$R/checks; I=$R/evidence/inputs; M=$I/maven-base
bad=0
run() { want=$1; name=$2; shift 2
	out=$("$@" 2>&1); got=$?
	[ "$got" = "$want" ] && s=ok || { s=WRONG; bad=1; }
	printf '%s\t%s\texit %s (want %s)\t%s\n' "$s" "$name" "$got" "$want" "$(tail -1 <<<"$out")"; }
run 0 "no-maven: repository" $C/no-maven.sh
run 1 "no-maven: one mvn call in a prototype script" $C/no-maven.sh $I/prototype-mvn-tree
run 0 "no-maven: mvn named only in the run record" $C/no-maven.sh $I/record-tree
run 0 "no-maven: tree with no Maven" $C/no-maven.sh $I/clean-tree
run 0 "archived-repo: repository" $C/archived-repo.sh
run 1 "archived-repo: tree with the archived URL" $C/archived-repo.sh $I/archived-tree
run 0 "archived-repo: tree with no archived URL" $C/archived-repo.sh $I/clean-tree
run 0 "lock-complete: coursier lock" python3 $C/lock-complete.py $I/lock-coursier-complete.json $I/requested-javafx-win.txt
run 1 "lock-complete: maven-resolver lock under HTTP 429" python3 $C/lock-complete.py $I/lock-maven-resolver-incomplete.json $I/requested-javafx-win.txt
run 0 "chunk-coverage: 14 chunks of 20" python3 $C/chunk-coverage.py $I/chunks-all.tsv
run 1 "chunk-coverage: one body dropped" python3 $C/chunk-coverage.py $I/chunks-one-dropped.tsv
run 1 "chunk-coverage: 4 chunks only" python3 $C/chunk-coverage.py $I/chunks-four.tsv
run 0 "test-parity: Maven base against itself" python3 $C/test-parity.py $M/TlaPlugin $M/TlaPlugin
run 1 "test-parity: two ported packages only" python3 $C/test-parity.py $M/TlaPlugin $I/bazel-tests-ported-subset
run 0 "entry-lists: use-core jar against itself" python3 $C/entry-lists.py $M/use-core/use-core-7.5.0.jar.entries $M/use-core/use-core-7.5.0.jar.entries $I/entries-allow.txt
run 1 "entry-lists: use-core jar without module-info.class" python3 $C/entry-lists.py $M/use-core/use-core-7.5.0.jar.entries $I/use-core-entries-without-module-info.txt $I/entries-allow.txt
run 0 "provided-leak: Maven classpath of the TLA+ plugin" python3 $C/provided-leak.py $M/use-gui/deps-list.txt $M/TlaPlugin/deps-list.txt
run 1 "provided-leak: generated Bazel classpath of the TLA+ plugin" python3 $C/provided-leak.py $M/use-gui/deps-list.txt $I/bazel-tla-compile-classpath.txt
AQ=tools/buildgen/fixtures/aquery/tla-javac.json
LEAK_DUMP=$(mktemp --suffix=.json); trap 'rm -f "$LEAK_DUMP"' EXIT
python3 - "$AQ" "$LEAK_DUMP" <<'PY'
import json, sys
d = json.load(open(sys.argv[1]))
labels = {t["id"]: t["label"] for t in d["targets"]}
for a in d["actions"]:
    if labels[a["targetId"]] == "//plugins/TlaPlugin:TlaPlugin" and "--direct_dependencies" in a["arguments"]:
        a["arguments"].insert(a["arguments"].index("--direct_dependencies") + 1,
            "bazel-out/k8-fastbuild/bin/external/rules_jvm_external++maven+m2_gui/org/projectlombok/lombok/1.18.42/header_lombok-1.18.42.jar")
json.dump(d, open(sys.argv[2], "w"))
PY
run 0 "provided-leak: direct dependencies of the TLA+ plugin Javac action" python3 $C/provided-leak.py $M/use-gui/deps-list.txt $AQ //plugins/TlaPlugin:TlaPlugin
run 1 "provided-leak: Lombok planted among the direct dependencies" python3 $C/provided-leak.py $M/use-gui/deps-list.txt "$LEAK_DUMP" //plugins/TlaPlugin:TlaPlugin
run 0 "version-skew: TLA+ plugin against the single lock" python3 $C/version-skew.py $I/maven-base-tla-only $I/lock-single-version.json
run 1 "version-skew: every module against the single lock" python3 $C/version-skew.py $M $I/lock-single-version.json
if [ "${1:-}" = --maven ]; then
	F=${FAULTS:?set FAULTS to the folder of the planted-fault patches}
	run 1 "planted-fault: JPMS fault, use-core alone" $C/planted-fault.sh $F/F1-jpms-export-removed.patch 'is not visible' -- ./mvnw -B -q -o -pl use-core compile
	run 0 "planted-fault: JPMS fault, use-gui and use-core" $C/planted-fault.sh $F/F1-jpms-export-removed.patch 'is not visible' -- ./mvnw -B -q -o -pl use-gui -am compile
	run 0 "planted-fault: unused variable, TLA+ plugin" $C/planted-fault.sh $F/F2-unused-variable.patch '\[UnusedVariable\]' -- ./mvnw -B -q -o -pl plugins/TlaPlugin -am compile
	run 0 "lombok-callers: caller in the TLA+ plugin" $C/lombok-callers.sh $F/F3-lombok-caller.patch -- ./mvnw -B -q -o -pl plugins/TlaPlugin -am compile
	run 0 "reproducible: use-core jar, two Maven builds" $C/reproducible.sh use-core/target/use-core-7.5.0.jar -- ./mvnw -B -q -o -pl use-core package -DskipTests
fi
exit $bad
