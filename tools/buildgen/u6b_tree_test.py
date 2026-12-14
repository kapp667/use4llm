"""Claims of U6 lot B (spec 3) that the committed tree itself answers: the shape of `pr.yml` and `full.yml`, the
outside-Bazel list, the fault table, the verify-build features, and the behavior of the three shell gates around Bazel
(`writes-outside.sh`, `noop-build.sh`, `check-runners.sh`), which the tests run on scratch inputs with a fake `bazel`.
Claims that need the real Bazel (the shape test on a planted workflow, `//build/faults:all`, `reproducible.sh`) are the
targets of the tree and the hidden checks.

The checkout comes from $U1_SOURCE_ROOT, as for u6_tree_test (the host sandbox hides the tree).
"""
import os
import re
import shutil
import subprocess
import tempfile
import unittest

from tools.buildgen.u4_tree_test import ROOT, exists, read

WORKFLOWS = ".github/workflows"
CONTAINER = r"ubuntu:24\.04@sha256:[0-9a-f]{64}"
# The flag rows of shape.md section 5 (spec B6)
BAZELRC_FLAGS = [
    "--java_runtime_version=remotejdk_21", "--tool_java_runtime_version=remotejdk_21",
    "--java_language_version=21", "--tool_java_language_version=21", "--check_direct_dependencies=error",
    "--flaky_test_attempts=1", "--@rules_python//python/config_settings:bootstrap_impl=script",
    "--enable_platform_specific_config", "--experimental_use_hermetic_linux_sandbox",
    "--spawn_strategy=linux-sandbox", "--lockfile_mode=error", "--experimental_disk_cache_gc_max_size=3G",
]
# The steps of job `ci`, in order (spec B9): a marker that names each one
CI_STEPS = [
    "apt-get install", "actions/checkout", "safe.directory", "actions/cache/restore", "sha256sum --check",
    "command -v java", "ci/writes-outside.sh snap", "buildgen -- check", "//ci:hygiene", "//ci:role_split",
    "//ci:tla_base", "//ci:skill_sync", "bazel build --config=ci //...", "ep_aquery", "gate_levels",
    "--test_tag_filters=gate-pr,-host", "--test_tag_filters=host", "ci/noop-build.sh", "ci/writes-outside.sh snap",
    "ci/check-runners.sh", "ci/check-cache-size.sh", "actions/upload-artifact", "actions/cache/save",
]


def jobs(workflow):
    """{job name: its text} of a workflow file."""
    text = read(f"{WORKFLOWS}/{workflow}")
    body = text.split("\njobs:\n", 1)[1]
    parts = re.split(r"(?m)^  ([A-Za-z0-9_-]+):\s*$", body)
    return {parts[i]: parts[i + 1] for i in range(1, len(parts), 2)}


def steps(job_text):
    return re.split(r"(?m)^      - ", job_text)[1:]


def run_lines(job_text):
    """Every single-line `run: <command>` of a job."""
    return [m.group(1).strip() for m in re.finditer(r"(?m)^\s+run:\s+(?![|>])(\S.*)$", job_text)]


def bazel_test_lines(text):
    return [l.strip() for l in text.splitlines() if re.search(r"\bbazel test\b", l) and not l.strip().startswith("#")]


def tsv(path):
    return [l.split("\t") for l in read(path).splitlines() if l.strip()]


class Workflows(unittest.TestCase):
    def test_b1_the_workflow_folder_exports_the_workflow_files(self):
        text = read(f"{WORKFLOWS}/BUILD.bazel")
        for f in ("pr.yml", "full.yml"):
            self.assertIn(f, text)

    def test_b2_every_job_that_runs_bazel_is_in_the_pinned_container_with_privileged(self):
        for wf in ("pr.yml", "full.yml", "release.yml"):
            for name, text in jobs(wf).items():
                if re.search(r"\bbazel (build|test|run)\b", text):
                    with self.subTest(f"{wf}:{name}"):
                        self.assertRegex(text, r"(?m)^\s+image: " + CONTAINER + "$")
                        self.assertRegex(text, r"(?m)^\s+options: --privileged$")

    def test_b3_no_workflow_and_no_bazelrc_line_skips_the_validation_actions(self):
        for f in sorted(os.listdir(os.path.join(ROOT, WORKFLOWS))):
            if f.endswith(".yml"):
                self.assertNotIn("--norun_validations", read(f"{WORKFLOWS}/{f}"), f)
        self.assertNotIn("--norun_validations", read(".bazelrc"))

    def test_b4_pr_tests_use_exactly_the_two_allowed_filters(self):
        lines = bazel_test_lines(read(f"{WORKFLOWS}/pr.yml"))
        self.assertTrue(lines)
        for l in lines:
            self.assertRegex(l, r"--test_tag_filters=(gate-pr,-host|host)(\s|$)", l)
        self.assertTrue(any("--test_tag_filters=gate-pr,-host" in l for l in lines))
        self.assertTrue(any("--test_tag_filters=host" in l and "--config=host" in l for l in lines))

    def test_b4_full_tests_use_exactly_the_two_allowed_filters(self):
        lines = bazel_test_lines(read(f"{WORKFLOWS}/full.yml"))
        self.assertTrue(lines)
        for l in lines:
            self.assertRegex(l, r"--test_tag_filters=(gate-pr,gate-full,-host|host)(\s|$)", l)
        self.assertTrue(any("--test_tag_filters=gate-pr,gate-full,-host" in l for l in lines))

    def test_b4_release_tests_the_non_host_targets_in_the_sandbox_then_the_host_targets_on_the_host(self):
        text = read(f"{WORKFLOWS}/release.yml")
        lines = bazel_test_lines(text)
        self.assertEqual(len(lines), 2, lines)
        sandbox, host = lines
        self.assertRegex(sandbox, r"--test_tag_filters=-host(\s|$)", sandbox)
        self.assertNotIn("--config=host", sandbox)
        self.assertRegex(host, r"--config=host\b.*--test_tag_filters=host(\s|$)", host)
        self.assertRegex(text, r"(?m)^\s+U1_SOURCE_ROOT: \$\{\{ github\.workspace \}\}$")

    def test_b6_bazelrc_holds_every_flag_of_the_toolchain_table(self):
        rc = read(".bazelrc")
        for flag in BAZELRC_FLAGS:
            self.assertIn(flag, rc)

    def test_b7_pr_has_the_jobs_ci_and_verdict_and_verdict_needs_ci(self):
        j = jobs("pr.yml")
        self.assertEqual(sorted(j), ["ci", "verdict"])
        self.assertRegex(j["verdict"], r"(?m)^    needs: \[ci\]$")
        self.assertRegex(j["verdict"], r"(?m)^    if: always\(\)$")

    def test_b7_full_runs_the_same_setup_steps_as_pr(self):
        def setup(job_text):
            out = []
            for s in steps(job_text):
                out.append(re.sub(r"(?m)^\s*#.*$", "", s).strip())
                if "command -v java" in s:
                    return out
            return out
        pr, full = setup(jobs("pr.yml")["ci"]), setup(jobs("full.yml")["full"])
        self.assertGreaterEqual(len(pr), 6)
        self.assertEqual(full, pr, "setup steps of full.yml:full differ from pr.yml:ci")

    def test_b8_no_workflow_calls_maven(self):
        for f in sorted(os.listdir(os.path.join(ROOT, WORKFLOWS))):
            if f.endswith(".yml"):
                for n, line in enumerate(read(f"{WORKFLOWS}/{f}").splitlines(), 1):
                    if not line.lstrip().startswith("#"):
                        self.assertIsNone(re.search(r"(^|[\s/'\"])mvnw?(\s|$|')", line), f"{f}:{n}: calls Maven")


class PrJob(unittest.TestCase):
    def setUp(self):
        self.text = jobs("pr.yml")["ci"]
        self.steps = steps(self.text)

    def index(self, marker, after=-1):
        for i, s in enumerate(self.steps):
            if i > after and marker in s:
                return i
        self.fail(f"no step after #{after} holds {marker!r}")

    def test_b9_the_steps_run_in_the_listed_order(self):
        at = -1
        for marker in CI_STEPS:
            at = self.index(marker, at)

    def test_b9_the_checkout_fetches_the_whole_history(self):
        s = self.steps[self.index("actions/checkout")]
        self.assertRegex(s, r"fetch-depth: 0")

    def test_b9_the_git_checks_run_between_the_model_check_and_the_build(self):
        lo, hi = self.index("buildgen -- check"), self.index("bazel build --config=ci //...")
        for marker in ("//ci:hygiene", "//ci:role_split", "//ci:tla_base", "//ci:skill_sync"):
            self.assertTrue(lo < self.index(marker) < hi, marker)

    def test_b9_the_testlogs_are_uploaded_even_after_a_failure(self):
        s = self.steps[self.index("actions/upload-artifact")]
        self.assertIn("bazel-testlogs", s)
        self.assertRegex(s, r"(?m)^\s+if: always\(\)")

    def test_b9_the_writes_diff_runs_after_the_last_bazel_command(self):
        diff = self.index("ci/writes-outside.sh diff")
        last_bazel = max(i for i, s in enumerate(self.steps) if re.search(r"\bbazel (build|test|run)\b|noop-build", s))
        self.assertGreater(diff, last_bazel)

    def test_b10_the_unused_input_is_gone(self):
        self.assertNotIn("every-steps-chunk", read(f"{WORKFLOWS}/pr.yml"))

    def test_b11_verdict_keeps_its_cancel_logic(self):
        v = jobs("pr.yml")["verdict"]
        self.assertIn("ci was cancelled by the newer commit", v)
        self.assertIn("git/ref/$ref", v)


class FullJob(unittest.TestCase):
    def test_b17_triggers_and_jobs(self):
        text = read(f"{WORKFLOWS}/full.yml")
        self.assertRegex(text, r"cron: '17 3 \* \* \*'")
        self.assertRegex(text, r"(?m)^  workflow_dispatch:")
        self.assertRegex(text, r"(?m)^      nightly:")
        self.assertRegex(text, r"(?m)^  workflow_call:")
        self.assertRegex(text, r"(?m)^      ref:")
        self.assertEqual(sorted(jobs("full.yml")), ["full", "report"])

    def test_b17_the_full_job_runs_faults_and_the_reproducibility_check(self):
        j = jobs("full.yml")["full"]
        self.assertIn("//build/faults:all", j)
        self.assertIn("ci/reproducible.sh", j)
        self.assertIn("actions/cache/save", j)

    def test_b17_the_report_job_is_still_the_issue_opener(self):
        r = jobs("full.yml")["report"]
        self.assertIn("needs: [full]", r)
        self.assertIn("Full checks fail on", r)

    def test_b18_the_nightly_test_empties_the_disk_cache_after_the_config(self):
        lines = [l for l in bazel_test_lines(read(f"{WORKFLOWS}/full.yml")) if "--nocache_test_results" in l]
        self.assertTrue(lines, "no nightly test command")
        for l in lines:
            self.assertRegex(l, r"--config=ci .*--nocache_test_results --disk_cache=(\s|$)", l)

    def test_b18_the_plain_run_keeps_the_cache(self):
        plain = [l for l in bazel_test_lines(read(f"{WORKFLOWS}/full.yml"))
                 if "gate-full" in l and "--nocache_test_results" not in l]
        self.assertTrue(plain, "the push run needs a test command with the cache")


class OutsideBazel(unittest.TestCase):
    def test_b5_header_and_rows(self):
        rows = tsv("ci/outside-bazel.tsv")
        self.assertEqual(rows[0], ["workflow", "job", "step", "command", "reason", "measured"])
        self.assertGreater(len(rows), 1)
        for r in rows[1:]:
            self.assertEqual(len(r), 6, r)
            self.assertTrue(all(c.strip() for c in r), r)

    def test_b5_every_row_names_a_command_of_its_workflow(self):
        for wf, job, step, cmd, _, _ in tsv("ci/outside-bazel.tsv")[1:]:
            with self.subTest(f"{wf}:{job}:{step}"):
                text = read(f"{WORKFLOWS}/{wf}")
                self.assertIn(job, jobs(wf))
                self.assertIn(cmd, text, "stale row")
                self.assertIn(step, text, "stale row")

    def test_b5_every_single_line_command_outside_bazel_has_a_row(self):
        listed = {(r[0], r[1], r[3]) for r in tsv("ci/outside-bazel.tsv")[1:]}
        for wf in ("pr.yml", "full.yml"):
            for job, text in jobs(wf).items():
                if job in ("ci", "full"):
                    for cmd in run_lines(text):
                        if not cmd.startswith("bazel "):
                            self.assertIn((wf, job, cmd), listed, f"{wf}: job {job} runs {cmd!r}, not in ci/outside-bazel.tsv")

    def test_b5_the_inline_scripts_moved_to_files(self):
        for f in ("ci/check-runners.sh", "ci/check-cache-size.sh", "ci/writes-outside.sh", "ci/noop-build.sh",
                  "ci/reproducible.sh"):
            self.assertTrue(exists(f), f)
        text = read(f"{WORKFLOWS}/pr.yml")
        self.assertNotIn("check_runners()", text)
        self.assertNotIn("du -sk", text)


class Faults(unittest.TestCase):
    def test_b20_the_table_has_its_header_and_one_row_per_visible_fault(self):
        rows = tsv("build/faults/faults.tsv")
        self.assertEqual(rows[0], ["patch", "regex", "command", "origin"])
        self.assertGreaterEqual(len(rows) - 1, 38)
        for r in rows[1:]:
            self.assertEqual(len(r), 4, r)
            self.assertTrue(r[1].strip() and r[2].strip() and r[3].strip(), r)

    def test_b20_a_row_has_its_patch_or_names_a_script_that_plants_the_fault(self):
        for patch, _, command, _ in tsv("build/faults/faults.tsv")[1:]:
            if not exists(f"build/faults/{patch}"):
                self.assertRegex(command, r"noop-build\.sh|writes-outside\.sh|reproducible\.sh|upstream_pom_sync", patch)

    def test_b21_the_runner_is_a_binary_of_the_faults_package(self):
        text = read("build/faults/BUILD.bazel")
        self.assertRegex(text, r'name = "all"')
        self.assertRegex(text, r"sh_binary|py_binary")


class VerifyBuild(unittest.TestCase):
    FEATURES = ".claude/skills/verify-build/features"

    def test_k5_the_maven_era_features_are_replaced(self):
        for gone in ("outside-maven.md", "writes-under-target.md"):
            self.assertFalse(exists(f"{self.FEATURES}/{gone}"), gone)
        for new in ("outside-bazel.md", "writes-outside.md", "gate-levels.md", "faults.md"):
            self.assertTrue(exists(f"{self.FEATURES}/{new}"), new)

    def test_k5_the_rerun_feature_drives_the_noop_build_script(self):
        self.assertIn("noop-build.sh", read(f"{self.FEATURES}/rerun-does-no-work.md"))

    def test_k5_each_new_feature_names_its_fault(self):
        self.assertIn("/tmp/u6-fault", read(f"{self.FEATURES}/writes-outside.md"))
        self.assertIn("chunk_0", read(f"{self.FEATURES}/gate-levels.md"))
        self.assertIn("faults.tsv", read(f"{self.FEATURES}/faults.md"))


def script(rel):
    return os.path.join(ROOT, rel)


def sh(args, cwd, env, timeout=300):
    p = subprocess.run(["bash", *args], cwd=cwd, env=env, capture_output=True, text=True, timeout=timeout)
    return p.returncode, p.stdout + p.stderr


def base_env(home, **extra):
    return {"PATH": "/usr/local/bin:/usr/bin:/bin", "HOME": home, "LC_ALL": "C", **extra}


class WritesOutside(unittest.TestCase):
    """B12: `snap <file>` lists the working tree, ~/.java and /tmp to depth 2. `diff <before> <after>` reports the new ones."""

    def setUp(self):
        self.dir = tempfile.mkdtemp(prefix="wo-", dir=os.environ.get("TEST_TMPDIR"))
        self.addCleanup(shutil.rmtree, self.dir, True)
        self.repo, self.home = os.path.join(self.dir, "repo"), os.path.join(self.dir, "home")
        os.makedirs(self.repo)
        os.makedirs(self.home)
        git_env = {"GIT_CONFIG_GLOBAL": "/dev/null", "GIT_CONFIG_SYSTEM": "/dev/null"}
        self.env = base_env(self.home, **git_env)
        subprocess.run(["git", "init", "-q"], cwd=self.repo, env=self.env, check=True)
        with open(os.path.join(self.repo, "tracked.txt"), "w") as f:
            f.write("x\n")
        self.marks = []
        self.rt = tempfile.mkdtemp(prefix="u6-rt-", dir="/tmp")
        self.addCleanup(shutil.rmtree, self.rt, True)
        self.env["RUNNER_TEMP"] = self.rt

    def snap(self, name):
        code, out = sh([script("ci/writes-outside.sh"), "snap", os.path.join(self.dir, name)], self.repo, self.env)
        self.assertEqual(code, 0, out)

    def diff(self):
        return sh([script("ci/writes-outside.sh"), "diff", os.path.join(self.dir, "before"), os.path.join(self.dir, "after")],
                  self.repo, self.env)

    def mark(self):
        p = tempfile.mkdtemp(prefix="u6-wo-", dir="/tmp")
        self.addCleanup(shutil.rmtree, p, True)
        return p

    def test_b12_nothing_new_exits_0_and_prints_nothing(self):
        self.snap("before")
        self.snap("after")
        self.assertEqual(self.diff(), (0, ""))

    def test_b12_a_new_entry_in_tmp_fails_and_is_named(self):
        self.snap("before")
        p = self.mark()
        self.snap("after")
        code, out = self.diff()
        self.assertEqual(code, 1, out)
        self.assertIn(f"new entry outside Bazel's output tree: {p}", out)

    def test_b12_a_new_entry_two_levels_down_in_tmp_is_seen(self):
        self.snap("before")
        p = self.mark()
        open(os.path.join(p, "inner"), "w").close()
        self.snap("after")
        code, out = self.diff()
        self.assertEqual(code, 1, out)
        self.assertIn(os.path.join(p, "inner"), out)

    def test_b12_a_new_untracked_file_in_the_working_tree_is_named(self):
        self.snap("before")
        open(os.path.join(self.repo, "stray.txt"), "w").close()
        self.snap("after")
        code, out = self.diff()
        self.assertEqual(code, 1, out)
        self.assertIn("stray.txt", out)

    def test_b12_a_new_entry_under_dot_java_is_named(self):
        self.snap("before")
        os.makedirs(os.path.join(self.home, ".java", "prefs"))
        self.snap("after")
        code, out = self.diff()
        self.assertEqual(code, 1, out)
        self.assertIn(".java", out)

    def test_b12_the_bazel_convenience_symlinks_are_not_reported(self):
        self.snap("before")
        os.symlink("/nonexistent/out", os.path.join(self.repo, "bazel-bin"))
        os.symlink("/nonexistent/out", os.path.join(self.repo, "bazel-testlogs"))
        self.snap("after")
        self.assertEqual(self.diff(), (0, ""))

    def test_b12_entries_under_runner_temp_are_not_reported(self):
        self.snap("before")
        open(os.path.join(self.rt, "build.log"), "w").close()
        os.makedirs(os.path.join(self.rt, "sub"))
        self.snap("after")
        self.assertEqual(self.diff(), (0, ""))

    def test_b12_an_entry_present_before_and_after_is_not_new(self):
        p = self.mark()
        self.snap("before")
        self.snap("after")
        self.assertEqual(self.diff(), (0, ""))
        self.assertTrue(os.path.isdir(p))


class NoopBuild(unittest.TestCase):
    """B15: the script builds `//...` twice and passes when the second summary shows no action other than `internal`."""

    FIRST = "INFO: 41 processes: 30 internal, 11 linux-sandbox.\nINFO: Build completed successfully, 41 total actions\n"

    def run_script(self, second, *flags):
        d = tempfile.mkdtemp(prefix="nb-", dir=os.environ.get("TEST_TMPDIR"))
        self.addCleanup(shutil.rmtree, d, True)
        os.makedirs(os.path.join(d, "bin"))
        count = os.path.join(d, "count")
        calls = os.path.join(d, "calls")
        for name, text in (("first", self.FIRST), ("second", second)):
            with open(os.path.join(d, name), "w") as f:
                f.write(text)
        fake = os.path.join(d, "bin", "bazel")
        with open(fake, "w") as f:
            f.write(f'#!/bin/bash\necho "$*" >> {calls}\nn=$(wc -l < {calls})\n'
                    f'if [ "$n" -le 1 ]; then cat {d}/first; else cat {d}/second; fi >&2\n')
        os.chmod(fake, 0o755)
        env = base_env(d)
        env["PATH"] = os.path.join(d, "bin") + ":" + env["PATH"]
        code, out = sh([script("ci/noop-build.sh"), *flags], d, env)
        if not os.path.exists(calls):
            return code, out, []
        with open(calls) as f:
            return code, out, f.read().splitlines()

    def test_b15_a_second_build_with_only_internal_processes_passes(self):
        code, out, calls = self.run_script(
            "INFO: 1 process: 1728 action cache hit, 1 internal.\nINFO: Build completed successfully, 1 total action\n")
        self.assertEqual(code, 0, out)
        self.assertEqual(len(calls), 2)

    def test_b15_a_second_build_with_zero_total_actions_passes(self):
        code, out, _ = self.run_script("INFO: Build completed successfully, 0 total actions\n")
        self.assertEqual(code, 0, out)

    def test_b15_a_second_build_that_runs_a_sandboxed_action_fails_and_says_so(self):
        code, out, calls = self.run_script(
            "INFO: 2 processes: 1 internal, 1 linux-sandbox.\nINFO: Build completed successfully, 2 total actions\n")
        self.assertEqual(code, 1, out)
        self.assertIn("2 processes: 1 internal, 1 linux-sandbox", out)
        self.assertIn("the no-op build ran actions", out)
        self.assertEqual(len(calls), 2)

    def test_b15_one_action_that_is_not_internal_fails(self):
        code, out, _ = self.run_script(
            "INFO: 1 process: 1 linux-sandbox.\nINFO: Build completed successfully, 1 total action\n")
        self.assertEqual(code, 1, out)
        self.assertIn("the no-op build ran actions", out)

    def test_b15_both_builds_get_the_flags_and_the_whole_tree(self):
        _, _, calls = self.run_script("INFO: Build completed successfully, 0 total actions\n", "--config=ci")
        self.assertEqual(len(calls), 2)
        for c in calls:
            self.assertTrue(c.startswith("build "), c)
            self.assertIn("--config=ci", c)
            self.assertIn("//...", c)


class CheckRunners(unittest.TestCase):
    """K3: only linux-sandbox, internal, disk cache hit and action cache hit are accepted in the build and test logs."""

    def run_logs(self, build, test):
        d = tempfile.mkdtemp(prefix="cr-", dir=os.environ.get("TEST_TMPDIR"))
        self.addCleanup(shutil.rmtree, d, True)
        for name, text in (("build.log", build), ("test.log", test)):
            with open(os.path.join(d, name), "w") as f:
                f.write(text)
        env = base_env(d, RUNNER_TEMP=d)
        return sh([script("ci/check-runners.sh"), os.path.join(d, "build.log"), os.path.join(d, "test.log")], d, env)

    GOOD = "INFO: 41 processes: 10 disk cache hit, 20 internal, 11 linux-sandbox.\nINFO: Build completed successfully\n"

    def test_k3_logs_with_only_allowed_runners_pass(self):
        code, out = self.run_logs(self.GOOD, self.GOOD.replace("41 processes", "40 processes"))
        self.assertEqual(code, 0, out)

    def test_k3_a_worker_in_the_build_log_fails_and_is_named(self):
        code, out = self.run_logs("INFO: 3 processes: 2 internal, 1 worker.\n", self.GOOD)
        self.assertNotEqual(code, 0, out)
        self.assertIn("worker", out)

    def test_k3_a_local_action_in_the_test_log_fails(self):
        code, out = self.run_logs(self.GOOD, "INFO: 3 processes: 2 internal, 1 local.\n")
        self.assertNotEqual(code, 0, out)
        self.assertIn("local", out)


if __name__ == "__main__":
    unittest.main()
