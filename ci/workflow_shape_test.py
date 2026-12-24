"""Checks the shape of the workflows (U6 spec B1 to B8): the pinned container of every job that runs Bazel, no
--norun_validations, the tag filters of the test commands and where the host tests run, the list of the commands that run outside Bazel, the flags of
.bazelrc, the jobs and the setup steps, and no call of Maven.

Usage: workflow_shape_test.py <workflow>... --bazelrc <file> --outside <file>
Prints one line per problem on stderr and exits 1 when there is one.
"""
import os
import re
import sys

PIN = re.compile(r"^ubuntu:24\.04@sha256:[0-9a-f]{64}$")
BAZEL = re.compile(r"\bbazel\s+(build|test|run|aquery|query|coverage|cquery)\b")
PR_FILTERS = {"gate-pr,-host", "host"}
FULL_FILTERS = {"gate-pr,gate-full,-host", "host"}
# The flag rows of shape.md section 5, in the form .bazelrc holds them.
BAZELRC_FLAGS = [
    "--java_runtime_version=remotejdk_21", "--tool_java_runtime_version=remotejdk_21",
    "--java_language_version=21", "--tool_java_language_version=21", "--check_direct_dependencies=error",
    "--flaky_test_attempts=1", "--@rules_python//python/config_settings:bootstrap_impl=script",
    "--enable_platform_specific_config", "--experimental_use_hermetic_linux_sandbox",
    "--spawn_strategy=linux-sandbox", "--lockfile_mode=error", "--experimental_disk_cache_gc_max_size=3G",
]
ATTEMPT_FLAGS = ("--build_metadata=RUN=", "--build_metadata=RUNNER=", '--build_event_json_file="$RUNNER_TEMP/attempts-')
MAVEN = re.compile(r"(^|[\s/'\"])mvnw?(\s|$|')")


def jobs(text):
    """{job: its text}."""
    if "\njobs:\n" not in text:
        return {}
    parts = re.split(r"(?m)^  ([A-Za-z0-9_-]+):\s*$", text.split("\njobs:\n", 1)[1])
    return {parts[i]: parts[i + 1] for i in range(1, len(parts), 2)}


def steps(job_text):
    return re.split(r"(?m)^      - ", job_text)[1:]


def step_name(step):
    m = re.search(r"(?m)^\s*(?:- )?name:\s*(.+?)\s*$", step)
    return m.group(1) if m else ""


def run_lines(step):
    return [m.group(1).strip() for m in re.finditer(r"(?m)^\s+run:\s+(?![|>])(\S.*)$", step)]


def setup_steps(job_text):
    """The steps of a job up to the host-tool check, without comments."""
    out = []
    for s in steps(job_text):
        out.append(re.sub(r"(?m)^\s*#.*$", "", s).strip())
        if "command -v java" in s:
            break
    return out


def check_host_tests(name, job, body, errors):
    """Every `bazel test` keeps the host tests out of the sandbox (`-host` in its tag filter) or is the host form
    (`--config=host --test_tag_filters=host`). A job that runs the first form also runs the second, with U1_SOURCE_ROOT
    set in the same step."""
    sandboxed = host_form = False
    for step in steps(body):
        for line in step.splitlines():
            if line.lstrip().startswith("#") or not re.search(r"\bbazel test\b", line):
                continue
            f = re.search(r"--test_tag_filters=(\S+)", line)
            tags = f.group(1).split(",") if f else []
            if "--config=host" in line.split() and tags == ["host"]:
                if "U1_SOURCE_ROOT" in step:
                    host_form = True
                else:
                    errors.append(f"{name}: job {job}: host test command '{line.strip()}' does not set U1_SOURCE_ROOT")
            elif "-host" in tags:
                sandboxed = True
            else:
                errors.append(f"{name}: job {job}: '{line.strip()}' runs the host tests in the sandbox, "
                              "it must filter them out with -host or be --config=host --test_tag_filters=host")
    if sandboxed and not host_form:
        errors.append(f"{name}: job {job} filters out the host tests but never runs them with --config=host and U1_SOURCE_ROOT")


def check_workflow(path, text, errors, outside_rows):
    name = os.path.basename(path)
    if "--norun_validations" in text:
        errors.append(f"{name}: --norun_validations skips the validation actions")
    for n, line in enumerate(text.splitlines(), 1):
        if not line.lstrip().startswith("#") and MAVEN.search(line):
            errors.append(f"{name}:{n}: calls Maven")
    for job, body in jobs(text).items():
        if not BAZEL.search(body):
            continue
        image = re.search(r"(?m)^\s+image:\s*(\S+)\s*$", body)
        if not image or not PIN.match(image.group(1)):
            errors.append(f"{name}: job {job} runs bazel outside the pinned ubuntu:24.04 container")
        if not re.search(r"(?m)^\s+options:\s*--privileged\s*$", body):
            errors.append(f"{name}: job {job} runs bazel in a container without --privileged")
        allowed = {"pr.yml": PR_FILTERS, "full.yml": FULL_FILTERS}.get(name)
        for line in body.splitlines():
            if line.lstrip().startswith("#") or not re.search(r"\bbazel test\b", line):
                continue
            f = re.search(r"--test_tag_filters=(\S+)", line)
            if allowed is not None and (not f or f.group(1) not in allowed):
                errors.append(f"{name}: job {job}: '{line.strip()}' selects no allowed tag filter")
            # Issue #261: every test attempt of CI is kept, with its run and runner.
            if allowed is not None and not all(x in line for x in ATTEMPT_FLAGS):
                errors.append(f"{name}: job {job}: '{line.strip()}' does not record its test attempts ({', '.join(ATTEMPT_FLAGS)})")
        if allowed is not None and re.search(r"\bbazel test\b", body) and not re.search(
                r"(?ms)^      - name: Upload the record of every test attempt\n        if: always\(\)\n.*?path: \$\{\{ runner\.temp \}\}/attempts-\*\.json$",
                body):
            errors.append(f"{name}: job {job} does not upload the test attempts with if: always()")
        check_host_tests(name, job, body, errors)
        if name in ("pr.yml", "full.yml", "upstream-intake.yml", "model-status.yml"):
            for step in steps(body):
                for cmd in run_lines(step):
                    if not cmd.startswith("bazel ") and (name, job, step_name(step), cmd) not in outside_rows:
                        errors.append(f"{name}: job {job}: step '{step_name(step)}' runs '{cmd}', not in ci/outside-bazel.tsv")


def main(argv):
    workflows = [a for a in argv if a.endswith(".yml")]
    bazelrc = argv[argv.index("--bazelrc") + 1]
    outside = argv[argv.index("--outside") + 1]
    errors = []
    with open(outside, encoding="utf-8") as f:
        rows = [line.rstrip("\n").split("\t") for line in f if line.strip()]
    if rows[0] != ["workflow", "job", "step", "command", "reason", "measured"]:
        errors.append("ci/outside-bazel.tsv: header is not workflow, job, step, command, reason, measured")
    outside_rows = set()
    for r in rows[1:]:
        if len(r) != 6 or not all(c.strip() for c in r):
            errors.append(f"ci/outside-bazel.tsv: a row needs six non-empty fields: {r}")
            continue
        outside_rows.add((r[0], r[1], r[2], r[3]))
    texts = {}
    for path in workflows:
        with open(path, encoding="utf-8") as f:
            texts[os.path.basename(path)] = f.read()
        check_workflow(path, texts[os.path.basename(path)], errors, outside_rows)
    used = set()
    for name, text in texts.items():
        for job, body in jobs(text).items():
            for step in steps(body):
                for cmd in run_lines(step):
                    used.add((name, job, step_name(step), cmd))
    for row in sorted(outside_rows - used):
        if row[0] in texts:
            errors.append(f"ci/outside-bazel.tsv: stale row {row}")
    with open(bazelrc, encoding="utf-8") as f:
        rc = f.read()
    if "--norun_validations" in rc:
        errors.append(".bazelrc: --norun_validations skips the validation actions")
    for flag in BAZELRC_FLAGS:
        if flag not in rc:
            errors.append(f".bazelrc: missing {flag}")
    if "pr.yml" in texts:
        pr_jobs = jobs(texts["pr.yml"])
        if sorted(pr_jobs) != ["ci", "verdict"]:
            errors.append(f"pr.yml: jobs are {sorted(pr_jobs)}, expected ci and verdict")
        elif not re.search(r"(?m)^    needs: \[ci\]$", pr_jobs["verdict"]):
            errors.append("pr.yml: job verdict does not need [ci]")
        if "full.yml" in texts and "ci" in pr_jobs:
            full_jobs = jobs(texts["full.yml"])
            if "full" not in full_jobs or setup_steps(full_jobs["full"]) != setup_steps(pr_jobs["ci"]):
                errors.append("setup steps of full.yml:full differ from pr.yml:ci")
    for e in errors:
        print(e, file=sys.stderr)
    print(f"workflow_shape_test: {len(workflows)} workflows, {len(errors)} errors")
    return 1 if errors else 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
