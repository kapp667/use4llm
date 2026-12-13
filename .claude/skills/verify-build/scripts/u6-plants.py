"""Plants of the U6 journeys. Run in the clone: python3 -I u6-plants.py <name> [args].
Each plant edits the exact code line of its target and exits 1 when it did not hit exactly the lines it expects."""
import os
import re
import sys


def sub(path, pattern, repl, count=1, flags=re.S):
    s = open(path).read()
    n, hits = re.subn(pattern, repl, s, flags=flags)
    if hits < 1 or (count and hits != count):
        sys.exit(f"plant: {hits} hits of {pattern!r} in {path}, wanted {count or 'at least 1'}")
    open(path, "w").write(n)


def insert_step(workflow, command):
    """A new step that runs `command`, just before the step that checks the generated build files."""
    path = f".github/workflows/{workflow}"
    lines = open(path).read().split("\n")
    hit = next((i for i, l in enumerate(lines) if re.search(r"run: .*buildgen.* check", l)), None)
    if hit is None:
        sys.exit("plant: no buildgen check step")
    start = hit
    while not re.match(r"^      - ", lines[start]):
        start -= 1
    while start > 0 and lines[start - 1].lstrip().startswith("#"):
        start -= 1
    lines[start:start] = ["      - name: Planted step", f"        run: {command}", ""]
    open(path, "w").write("\n".join(lines))


name, args = sys.argv[1], sys.argv[2:]
if name == "chunk0_gate_full":  # F1
    sub("prototypes/use-to-tla/ci/BUILD.bazel", r'(name = "chunk_0",\s*first = 0,\s*last = 19,\s*tags = \[")gate-pr("\])', r"\1gate-full\2")
elif name == "norun_validations":  # F2
    sub(".github/workflows/pr.yml", r"(run: bazel build --config=ci //\.\.\.)", r"\1 --norun_validations")
elif name == "full_filter_removed":  # F3
    sub(".github/workflows/full.yml", r"(bazel test --config=ci )--test_tag_filters=gate-pr,gate-full,-host ", r"\1", count=0)
elif name == "run_python":  # F4
    insert_step("pr.yml", "python3 ci/foo.py")
elif name == "mvn_readded":  # B8
    insert_step("pr.yml", "./mvnw -q verify")
elif name == "container_removed":  # F5
    sub(".github/workflows/pr.yml", r"\n      image: ubuntu:24\.04@sha256:[0-9a-f]{64}", "")
elif name == "hygiene_touches_tmp":  # F6
    sub("ci/hygiene.sh", r"\A(#![^\n]*\n)", r"\1touch /tmp/u6-fault\n")
elif name == "stamped_genrule":  # F7
    os.makedirs("build/probe/stamped", exist_ok=True)
    open("build/probe/stamped/BUILD.bazel", "w").write(
        'genrule(\n    name = "stamped",\n    outs = ["stamped.txt"],\n    cmd = "cat bazel-out/stable-status.txt > $@",\n    stamp = 1,\n)\n')
    # A no-cache genrule hits the action cache on the second build (measured); a stamped one reruns when the
    # workspace status changes, so the status script prints a new stable key at every build.
    open("build/probe/stamped/status.sh", "w").write('#!/usr/bin/env bash\necho "STABLE_U6_PLANT $(date +%s%N)"\n')
    os.chmod("build/probe/stamped/status.sh", 0o755)
    with open(".bazelrc", "a") as f:
        f.write("common --workspace_status_command=build/probe/stamped/status.sh\n")
elif name == "bazelisk_sha_in_full":  # B7
    sub(".github/workflows/full.yml", r"6539c12842ad76966f3d493e8f80d67caa84ec4a000e220d5459833c967c12bc", "7539c12842ad76966f3d493e8f80d67caa84ec4a000e220d5459833c967c12bc")
elif name == "bazelrc_flag_removed":  # B6
    sub(".bazelrc", r"\ncommon:linux --experimental_use_hermetic_linux_sandbox(?=\n)", "")
elif name == "sha_digit":  # A2
    sub("build/model.toml", r'(sha256 = "6c881ab0698e4e6ea235245f22832860544f17ba386442fe7e9d629f8cbedf8)7"', r'\g<1>8"')
elif name == "unquoted_arg":  # A10
    open("ci/x.sh", "w").write("#!/usr/bin/env bash\necho $1\n")
elif name == "unused_import":  # A10
    open("ci/x.py", "w").write("import os\n")
elif name == "bad_runs_on":  # A11
    sub(".github/workflows/pr.yml", r"runs-on: ubuntu-latest", "runs-on: ubuntu-latst", count=0)
elif name == "dead_link":  # A12
    s = open("README.md").read()
    open("README.md", "w").write(s + "\n[missing](docs/missing.html)\n")
elif name == "session_link_in_commit":  # A17 (commit message, made by the script)
    sys.exit(0)
elif name == "bad_faults_row":  # B21
    rows = open("build/faults/faults.tsv").read().split("\n")
    first = rows[1].split("\t")
    first[1] = "NEVER_MATCHES_ZZZ"
    rows.insert(2, "\t".join(first))
    open("build/faults/faults.tsv", "w").write("\n".join(rows))
else:
    sys.exit(f"plant: unknown {name}")
