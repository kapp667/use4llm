#!/usr/bin/env bash
# Claim: every Javac action of a target that Maven compiles with Error Prone runs Error Prone
#   2.41.0 with the flags of the module's POM, and no other Error Prone.
# Usage: ep-version.sh <expected flags file> <bazel target pattern>...
#   The flags file holds one javac argument per line: the Error Prone flags of the POM.
# Runs on: `bazel aquery --output=jsonproto` of the Javac actions of the production build.
# Pass predicate: each Javac action has an `error_prone_core-2.41.0` jar among its arguments, no
#   other `error_prone_core` version, no JavaBuilder that embeds one, and every line of the flags
#   file among its arguments. Exit 0 on pass, 1 on fail with one line per bad action.
# Broken variants: the default java_tools JavaBuilder, which embeds Error Prone 2.50.0, and a
#   plugin library that omits the Error Prone java_plugin.
# Cannot run before W7: it needs the production build.
set -u
flags=$1; shift
q=$(bazel aquery --output=jsonproto "mnemonic(\"Javac\", set($*))") || exit 2
python3 -I -c '
import json, sys
want = [l.rstrip("\n") for l in open(sys.argv[1]) if l.strip()]
acts = json.load(sys.stdin).get("actions", [])
bad = 0
for a in acts:
    args = a.get("arguments", [])
    vers = {s.split("error_prone_core-")[1].split(".jar")[0] for s in args if "error_prone_core-" in s}
    miss = [w for w in want if w not in args]
    if vers != {"2.41.0"} or any("JavaBuilder_deploy.jar" in s for s in args) or miss:
        bad += 1
        print(f"BAD {a.get(\"targetId\")}: error_prone_core {sorted(vers) or \"none\"}; missing flags {miss}")
print(f"{len(acts)} Javac actions; {bad} bad")
print("PASS" if acts and not bad else "FAIL")
sys.exit(0 if acts and not bad else 1)
' "$flags" <<<"$q"
