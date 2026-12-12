#!/usr/bin/env bash
# Fails when a module of the Maven reactor has integration tests but Failsafe ran none of them. A
# module that does not declare Failsafe runs none of its *IT classes, and Maven reports nothing.
#
# Usage, from the repository root, after the build wrote each module's target/failsafe-reports/:
#   ./mvnw -B -P checks -pl "$MODULES" -am -amd verify | tee maven.log
#   bash ci/check-failsafe-reports.sh maven.log
#
# The reactor is the list under "Reactor Build Order:" in the Maven output. Each entry is a module's
# artifactId, because no fork POM sets a <name>, and the tracked pom.xml with that artifactId gives
# its folder. A module with a tracked *IT.java file under src/test/java or src/it/java, or whose
# own pom.xml declares maven-failsafe-plugin under <build><plugins> or sets the property
# failsafe.required to true, must hold at least one
# target/failsafe-reports/TEST-*.xml report, and its reports must count at least one test.
# Exit 0: every such module ran its integration tests. Exit 1: a module ran none, an entry names no
# tracked POM, or the reactor list is empty. Exit 2: the Maven output is missing.
set -euo pipefail

maven_log="${1:-}"
if [ -z "$maven_log" ] || [ ! -s "$maven_log" ]; then
  echo "check-failsafe-reports: missing input, the output of the Maven build: '${maven_log}'" >&2
  exit 2
fi

root="$(git rev-parse --show-toplevel)"
tracked="$(git -C "$root" ls-files -- 'pom.xml' '*/pom.xml' | grep -v -E '(^|/)src/' || true)"
tests="$(git -C "$root" ls-files -- 'src/test/java/*IT.java' '*/src/test/java/*IT.java' 'src/it/java/*IT.java' '*/src/it/java/*IT.java')"

python3 -I - "$root" "$maven_log" "$tracked" "$tests" <<'EOF'
import glob
import os
import re
import sys
import xml.etree.ElementTree as ET

root, maven_log, tracked, tests = sys.argv[1], sys.argv[2], sys.argv[3].split(), sys.argv[4].split()
ns = {"m": "http://maven.apache.org/POM/4.0.0"}

# [INFO] Reactor Build Order:
# [INFO]
# [INFO] use-core                                                           [jar]
reactor, in_list = [], False
with open(maven_log, encoding="utf-8", errors="replace") as log:
    for line in log:
        line = line.rstrip("\n")
        if line.endswith("Reactor Build Order:"):
            in_list = True
            continue
        if in_list:
            entry = re.fullmatch(r"\[INFO\] (\S+) +\[\w[\w-]*\]", line)
            if entry:
                reactor.append(entry.group(1))
            elif reactor or line.strip() != "[INFO]":
                break
if not reactor:
    sys.exit(f"check-failsafe-reports: {maven_log} holds no 'Reactor Build Order:' list")

folders, declares = {}, set()
for pom in tracked:
    project = ET.parse(os.path.join(root, pom)).getroot()
    artifact = project.findtext("m:artifactId", namespaces=ns)
    folders[artifact] = os.path.dirname(pom) or "."
    # A plugin under <build><plugins>, not <pluginManagement>, runs in this module.
    # The property failsafe.required still holds when the plugin's declaration is deleted.
    if project.findtext("m:properties/m:failsafe.required", namespaces=ns) == "true" or any(
            p.findtext("m:artifactId", namespaces=ns) == "maven-failsafe-plugin"
            for p in project.findall("m:build/m:plugins/m:plugin", ns)):
        declares.add(artifact)

failed = 0
for module in reactor:
    if module not in folders:
        print(f"check-failsafe-reports: reactor module {module} has no tracked pom.xml", file=sys.stderr)
        failed = 1
        continue
    folder = folders[module]
    base = "" if folder == "." else f"{folder}/"
    its = [t for t in tests if t.startswith((f"{base}src/test/java/", f"{base}src/it/java/"))]
    if its:
        reason = f"has {len(its)} *IT.java files"
    elif module in declares:
        reason = "declares maven-failsafe-plugin or failsafe.required in its pom.xml"
    else:
        continue
    reports = sorted(glob.glob(os.path.join(root, folder, "target/failsafe-reports/TEST-*.xml")))
    count = sum(int(ET.parse(r).getroot().get("tests", "0")) for r in reports)
    if not reports:
        print(f"check-failsafe-reports: {folder} {reason} and no "
              f"target/failsafe-reports/TEST-*.xml report", file=sys.stderr)
        failed = 1
    elif count == 0:
        print(f"check-failsafe-reports: {folder} {reason} and its "
              f"{len(reports)} Failsafe reports count zero tests", file=sys.stderr)
        failed = 1
    else:
        print(f"check-failsafe-reports: {folder} ran {count} integration tests")
if failed:
    sys.exit(1)
print(f"check-failsafe-reports: every module with integration tests ran them, in a reactor of {len(reactor)} modules")
EOF
