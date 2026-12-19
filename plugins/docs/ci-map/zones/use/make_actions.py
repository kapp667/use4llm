#!/usr/bin/env python3
"""Write actions.tsv. Usage: make_actions.py <rw.tsv from rw_from_strace.py> <skill-checks.out> > actions.tsv
Rows whose reads/writes are "RW:<marker>" take them from rw.tsv; "LOCAL:<name>" seconds take the local time
that skill-checks.sh printed for <name> (under strace, load about 11 on 4 CPUs)."""
import re
import sys

rw = {l.split("\t")[0]: l.rstrip("\n").split("\t")[1:] for l in open(sys.argv[1])}
local = dict(re.findall(r"^PASS (\S+) \((\d+)s\)", open(sys.argv[2]).read(), re.M))
CI = "ci:run 48555149326 job 149182413039"
CIM = "ci:run 48555149326 job 149182413058"
J = "jar=use-gui/target/use-gui.jar (from U1); env USE_HOME (exported by skill-checks.sh:13); cwd=repo root (skill-checks.sh:12); $work tmp dir deleted on exit"
NEWMOD = "yes if added to root pom.xml <modules>; no under a fork-owned aggregator"
rows = [
	# script, action, command, reads, writes, seconds, timing_source, hidden_deps, target, detail, upstream_pom, jvm, evidence
	("pr.yml#maven", "M1 use-core build+tests", "mvn -B -P checks -pl $MODULES -am -amd verify (use-core part)", "use-core/src/**,use-core/pom.xml,pom.xml", "use-core/target/**", "35.3", CIM, "~/.m2 cache keyed on hashFiles(**/pom.xml)", "module", "already a reactor module; antlr 2.7s, compile 8.1s, surefire 19.6s (449 tests), jar 1.7s, failsafe 1.4s", "no change", "", "measured: CI log reactor summary and mojo_times.py"),
	("pr.yml#maven", "M2 use-gui build+tests", "same mvn (use-gui part)", "use-gui/src/**,use-gui/pom.xml,use-core jar", "use-gui/target/use-gui.jar,use-gui/target/**", "68", CIM, "reads use-core/target via reactor", "module", "compile 5.7s, surefire 20.0s (18 tests), assembly:single 12.2s, failsafe 29.9s (269 ITs)", "no change", "", "measured: CI log, mojo_times.py"),
	("pr.yml#maven", "M3 use-assembly zip", "same mvn (use-assembly part)", "use-gui jar,plugins/*/target/*.jar,use-assembly/pom.xml", "use-assembly/target/plugins/*,use-assembly/target/use-*-use-bin.zip", "7.6", CIM, "dependency:copy writes target/plugins read by M4", "module", "license 0.5s, dependency:copy 0.0s, assembly 7.0s", "no change", "", "measured: CI log, mojo_times.py"),
	("ci/check-jar-source.sh", "M4 jar source check", "bash ci/check-jar-source.sh", "use-assembly/target/plugins/*.jar,plugins/ModelValidator/target/ModelValidatorPlugin.jar,plugins/TlaPlugin/target/TlaPlugin.jar", "", "0.05", "local (worktree, strace)", "needs M3 and the plugin modules built in the same reactor; module map hard-coded at lines 14-17", "test-group", "Failsafe IT in use-assembly, phase integration-test, byte compare (to prototype item 4)", "yes: use-assembly/pom.xml", "", "measured: runs/check-jar-source.out, rw_from_strace.py"),
	("use-assembly/check-plugins.sh", "M5 zip plugin check", "bash use-assembly/check-plugins.sh use-assembly/target/use-*-use-bin.zip", "use-assembly/target/use-7.5.0-use-bin.zip", "$TMP", "1.06", "local (worktree, strace)", "glob on the zip name from the workflow; other_jars list hard-coded line 21", "test-group", "Failsafe IT in use-assembly after package (to prototype item 4)", "yes: use-assembly/pom.xml", "", "measured: runs/check-plugins.out"),
	("pr.yml#use-skills", "U1 build use-gui.jar", "mvn -B -pl use-core,use-gui -am package -DskipTests", "use-core/**,use-gui/**,poms", "use-gui/target/use-gui.jar", "30", CI + "; local 50.1s (mvn -o)", "writes the jar every U3..U12 read; no lock", "module", "removed: use-skill-checks depends on use-gui, so the reactor builds the jar", NEWMOD, "", "measured: CI step times, runs/mvn-package.log"),
	("pr.yml#use-skills", "U2 fetch USE 7.5.0", "gh release download v7.5.0 --repo useocl/use; sha256sum --check; unzip", "network github.com", "use-home/use-7.5.0", "3", CI, "GH_TOKEN; USE_HOME path passed as $1", "phase", "to prototype item 1: download-maven-plugin with sha256 in use-skill-checks, phase generate-test-resources; else shell", NEWMOD, "", "measured: CI step times"),
]
skills = [
	("ci/verification-sync.sh", "verification-sync", "bash ci/verification-sync.sh", "verification-sync", "shell", "compares SKILL.md sync commits with git diff over full history (fetch-depth 0); Maven has no such up-to-date check", "full git history; .claude/skills/*/SKILL.md", ""),
	(".claude/skills/verify-use/scripts/prove.sh", "verify-use", "bash .claude/skills/verify-use/scripts/prove.sh $work/verify-use", "drive.sh", "test-group", "JUnit @TestFactory over journeys/*/ in use-skill-checks, Failsafe, tag verify-use; 28 runs incl. control (to prototype item 2)", J + "; drive.sh sources ci/journeys/use-home.sh (MV_CACHE, curl fallback when USE_HOME unset); DRIVE_TIMEOUT", "0.46 per journey (13s/28 JVM runs, CI)"),
]
for name, file in [("label-transparency", "label_transparency.py"), ("assert-transparency", "assert_transparency.py"), ("powerset", "powerset_check.py"),
		("map", "map_check.py"), ("constants", "constants_check.py"), ("goto", "goto_check.py"), ("await", "await_check.py"), ("process", "process_check.py")]:
	extra = "; importlib loads verify-label-transparency/label_transparency.py" if name == "assert-transparency" else ""
	skills.append((".claude/skills/verify-%s/%s" % (name, file), "verify-" + name, "python3 -I .claude/skills/verify-%s/%s check --use-home $USE_HOME" % (name, file),
		"verify-%s/" % name, "phase", "exec-maven-plugin execution in use-skill-checks, phase integration-test, profile skill-checks (to prototype item 3)", J + extra, ""))
ci_secs = {"verification-sync": 0, "verify-use": 13, "verify-label-transparency": 87, "verify-assert-transparency": 122, "verify-powerset": 1,
	"verify-map": 1, "verify-constants": 0, "verify-goto": 3, "verify-await": 8, "verify-process": 22}
print("\t".join("zone script action command reads writes seconds timing_source hidden_deps target target_detail upstream_pom jvm_startup_s evidence".split()))
for r in rows:
	print("\t".join(("use",) + r))
for i, (script, name, cmd, marker, target, detail, deps, jvm) in enumerate(skills, 3):
	reads, writes = next((v for k, v in rw.items() if marker in k), ["not traced", "not traced"])
	src = "%s; local %ss under strace" % (CI, local.get(name, "n/a"))
	print("\t".join(["use", script, "U%d %s" % (i, name), cmd, reads, writes, str(ci_secs[name]), src, deps, target, detail,
		NEWMOD if target != "shell" else "no", jvm, "measured: CI log line 'PASS %s', runs/skill-checks.strace via rw_from_strace.py" % name]))
