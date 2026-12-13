"""Fails when a cherry-picked upstream commit changes a pom.xml and the pick's build/model.toml does not record
that POM's blob in `upstream_pom`: the upstream POM change was dropped.
Usage: bazel run //ci:upstream_pom_sync -- <range>   (exit 0, 1 on a dropped change, 2 when upstream cannot be read)"""
import os
import re
import subprocess
import sys
import tomllib

POM = re.compile(r"([a-z0-9-]+/)*pom\.xml")


def git(*args, check=True):
    r = subprocess.run(["git", *args], capture_output=True, text=True)
    if check and r.returncode:
        sys.exit(f"upstream_pom_sync: git {' '.join(args)} failed: {r.stderr.strip()}")
    return r


def main(argv):
    os.chdir(os.environ.get("BUILD_WORKSPACE_DIRECTORY", "."))
    url = os.environ.get("UPSTREAM_URL", "https://github.com/useocl/use")
    fetched, bad, seen = False, 0, 0
    for c in git("rev-list", "--reverse", argv[0]).stdout.split():
        for x in re.findall(r"^\(cherry picked from commit ([0-9a-f]{40})\)$", git("show", "-s", "--format=%B", c).stdout, re.MULTILINE):
            if git("cat-file", "-e", f"{x}^{{commit}}", check=False).returncode:
                if not fetched:
                    fetched = True
                    if git("fetch", "-q", "--no-tags", url, "main", check=False).returncode:
                        print(f"upstream_pom_sync: cannot fetch {url} main to read {x[:12]}", file=sys.stderr)
                        return 2
                if git("cat-file", "-e", f"{x}^{{commit}}", check=False).returncode:
                    print(f"upstream_pom_sync: {c[:12]} names {x[:12]}, which is not a commit of the fork or of upstream main: "
                          "not an upstream pick, skipped")
                    continue
            changed = [p for p in git("diff-tree", "-r", "--no-commit-id", "--name-only", x).stdout.split() if POM.fullmatch(p)]
            if not changed:
                continue
            table = tomllib.loads(git("show", f"{c}:build/model.toml").stdout).get("upstream_pom", {})
            for p in changed:
                seen += 1
                want = git("rev-parse", f"{x}:{p}", check=False).stdout.strip() or None
                if table.get(p) != want:
                    bad += 1
                    print(f"upstream_pom_sync: {c[:12]} picks {x[:12]}, which changes {p} to blob {want}, but "
                          f"build/model.toml at {c[:12]} records {table.get(p)}: the upstream POM change was dropped")
    if bad:
        return 1
    print(f"UPSTREAM POM SYNC OK ({seen} POM changes)")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
