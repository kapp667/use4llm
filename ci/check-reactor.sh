#!/usr/bin/env bash
# Fails when a tracked pom.xml outside a src/ folder is not a module of the Maven reactor. A module
# folder that no <modules> list names is never built and never checked, and Maven reports nothing.
#
# Usage, from the repository root:
#   ./mvnw -B -q -P checks org.apache.maven.plugins:maven-help-plugin:3.6.0:effective-pom \
#     -Doutput="$out/effective-pom.xml"
#   bash ci/check-reactor.sh "$out/effective-pom.xml"
#
# The effective POM must come from a run with every profile that adds a <module> active. Each
# module's basedir is read as the parent of its build directory, which is target/ in every module.
# Exit 0: every tracked POM is in the reactor. Exit 1: a POM is missing, or a list is empty.
# Exit 2: the effective POM is missing.
set -euo pipefail

effective_pom="${1:-}"
if [ -z "$effective_pom" ] || [ ! -s "$effective_pom" ]; then
  echo "check-reactor: missing input, the effective POM of the whole reactor: '${effective_pom}'" >&2
  exit 2
fi

root="$(git rev-parse --show-toplevel)"
tracked="$(git -C "$root" ls-files -- 'pom.xml' '*/pom.xml' | grep -v -E '(^|/)src/' || true)"

python3 -I - "$root" "$effective_pom" "$tracked" <<'EOF'
import os
import sys
import xml.etree.ElementTree as ET

root, effective_pom, tracked = sys.argv[1], sys.argv[2], sys.argv[3].split()
ns = {"m": "http://maven.apache.org/POM/4.0.0"}

doc = ET.parse(effective_pom).getroot()
projects = [doc] if doc.tag.endswith("}project") else doc.findall("m:project", ns)
reactor = set()
for p in projects:
    name = p.findtext("m:artifactId", namespaces=ns)
    build_dir = p.findtext("m:build/m:directory", namespaces=ns)
    if not build_dir or os.path.basename(build_dir) != "target":
        sys.exit(f"check-reactor: cannot read the basedir of module {name}: build directory '{build_dir}'")
    reactor.add(os.path.relpath(os.path.dirname(build_dir), root))

if not tracked:
    sys.exit("check-reactor: git lists no tracked pom.xml")
if not reactor:
    sys.exit("check-reactor: the effective POM lists no module")

missing = sorted(t for t in tracked if (os.path.dirname(t) or ".") not in reactor)
for t in missing:
    print(f"check-reactor: {t} is tracked but no <modules> list of the reactor names it", file=sys.stderr)
if missing:
    sys.exit(1)
print(f"check-reactor: all {len(tracked)} tracked POMs are in the reactor of {len(reactor)} modules")
EOF
