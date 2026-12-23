"""tlc_chunk: the steps check of one chunk of bodies, in two cached actions."""

def _home_of(files, short = False):
    for f in files:
        if f.path.endswith("/lib/use-gui.jar"):
            path = f.short_path if short else f.path
            return path[:-len("/lib/use-gui.jar")]
    fail("no lib/use-gui.jar in use_home")

def _tlc_chunk_impl(ctx):
    java = ctx.toolchains["@bazel_tools//tools/jdk:runtime_toolchain_type"].java_runtime
    home_files = ctx.files.use_home
    sc = ctx.file.steps_check
    specs = ctx.actions.declare_directory(ctx.label.name + "_specs")
    ctx.actions.run(
        executable = ctx.executable.driver,
        arguments = ["use", sc.path, java.java_executable_exec_path, _home_of(home_files), str(ctx.attr.first), str(ctx.attr.last), specs.path],
        inputs = depset([sc] + home_files, transitive = [java.files]),
        outputs = [specs],
        mnemonic = "UseChunk",
        env = {"PYTHONHASHSEED": "0"},
    )
    verdict = ctx.actions.declare_file(ctx.label.name + ".verdict")
    ctx.actions.run(
        executable = ctx.executable.driver,
        arguments = ["tlc", sc.path, java.java_executable_exec_path, ctx.file.tla2tools.path, specs.path, str(ctx.attr.first), str(ctx.attr.last), verdict.path],
        inputs = depset([sc, ctx.file.tla2tools, specs], transitive = [java.files]),
        outputs = [verdict],
        mnemonic = "TlcChunk",
        env = {"PYTHONHASHSEED": "0"},
    )
    script = ctx.actions.declare_file(ctx.label.name + ".sh")
    ctx.actions.write(script, "#!/usr/bin/env bash\ncat %s\nhead -n 1 %s | grep -q '^PASS '\n" % (verdict.short_path, verdict.short_path), is_executable = True)
    return [DefaultInfo(executable = script, runfiles = ctx.runfiles(files = [verdict]))]

tlc_chunk_test = rule(
    implementation = _tlc_chunk_impl,
    test = True,
    attrs = {
        "first": attr.int(mandatory = True),
        "last": attr.int(mandatory = True),
        "use_home": attr.label(default = "//use-assembly:use_home_tla"),
        "tla2tools": attr.label(default = "@tla2tools//file", allow_single_file = True),
        "steps_check": attr.label(default = "//.claude:skills/verify-tla-plugin-steps/steps_check.py", allow_single_file = True),
        "driver": attr.label(default = "//prototypes/use-to-tla/ci:tlc_chunk", executable = True, cfg = "exec"),
    },
    toolchains = ["@bazel_tools//tools/jdk:runtime_toolchain_type"],
)

def _runfiles_path(path):
    # A file of another repository has a short path that starts with "../", which is its runfiles path from `_main`.
    return path[len("../"):] if path.startswith("../") else "_main/" + path

def _tla_ci_test_impl(ctx):
    java = ctx.toolchains["@bazel_tools//tools/jdk:runtime_toolchain_type"].java_runtime
    py = ctx.toolchains["@rules_python//python:toolchain_type"].py3_runtime
    if not py or not py.interpreter:
        fail("%s: the Python toolchain has no interpreter file" % ctx.label)
    java_bin = _runfiles_path(java.java_home_runfiles_path)
    if ctx.attr.only and ctx.attr.skip:
        fail("%s: set only or skip, not both" % ctx.label)
    release = ctx.attr.use_release.label.workspace_name if ctx.attr.use_release else ""

    # The variable that a step reads, and the folder of the translator archive that the test names.
    translators = {
        var: archive.label.workspace_name + "/prototypes/use-to-tla/translator"
        for var, archive in [("E3_BASE_SRC", ctx.attr.translator), ("E1_BASE_SRC", ctx.attr.translator_e1)]
        if archive
    }
    script = ctx.actions.declare_file(ctx.label.name + ".sh")
    ctx.actions.write(script, """#!/usr/bin/env bash
# The prototype CI under Bazel (spec U5, lot B). Every input is in the runfiles; nothing is read from the host.
set -euo pipefail
S="$TEST_SRCDIR"
# The interpreter and the JDK of the build come first on PATH: the steps call `python3` and `java` by name.
export PATH="$S/{py}:$S/{java}/bin:$PATH"
need() {{ [ -e "$1" ] || {{ echo "missing input: $1" >&2; exit 2; }}; }}
need "$S/{tla}"
for d in {archives}; do need "$S/$d"; done
# The steps write next to their sources (translator/build), so they run on a copy of the folders that the test's
# data holds.
w="$TEST_TMPDIR/repo"
for d in prototypes/use-to-tla p2p/tla-plugin .claude/skills/tla-reference; do
  [ -d "$S/_main/$d" ] || continue
  mkdir -p "$w/$d"; cp -rL "$S/_main/$d/." "$w/$d/"
done
if [ -e "$S/_main/plugins/README.md" ]; then mkdir -p "$w/plugins"; cp -L "$S/_main/plugins/README.md" "$w/plugins/README.md"; fi
# USE_FORK: the layout of a Bazel build of the fork (bazel-bin/use-assembly/use_home/lib), with the jars of the
# use_home attribute. It stays empty for a test without one, whose steps do not run USE.
fork="$TEST_TMPDIR/fork"; mkdir -p "$fork/bazel-bin/use-assembly/use_home/lib"
if [ -n "{home}" ]; then
  core="$S/{home}/lib/use-core-7.5.0.jar"; gui="$S/{home}/lib/use-gui.jar"
  need "$core"; need "$gui"
  ln -s "$core" "$fork/bazel-bin/use-assembly/use_home/lib/use-core-7.5.0.jar"
  ln -s "$gui" "$fork/bazel-bin/use-assembly/use_home/lib/use-gui.jar"
fi
# The steps that this test runs (tla-ci.sh): TLA_CI_ONLY lists them, or TLA_CI_SKIP lists those of another test.
export TLA_CI_ONLY="{only}" TLA_CI_SKIP="{skip}"
# The steps copy the release and write into the copy, so it is a copy of files, not of runfiles links. It stays empty
# for a test without one.
mkdir -p "$TEST_TMPDIR/use-release"
if [ -n "{release}" ]; then cp -rL "$S/{release}/." "$TEST_TMPDIR/use-release/"; fi
export USE_FORK="$fork" USE_RELEASE="$TEST_TMPDIR/use-release" TLA2TOOLS="$S/{tla}"
{translators}# The steps start hundreds of short JVMs, whose time goes to start-up and compilation. With the first compiler tier
# alone, the steps take about a third less time and write the same logs.
export JAVA_TOOL_OPTIONS="-XX:TieredStopAtLevel=1"
status=0
"$w/prototypes/use-to-tla/ci/tla-ci.sh" "$TEST_TMPDIR/out" | tee "$TEST_TMPDIR/ci.txt" || status=$?
du -sh "$TEST_TMPDIR" || true
[ "$status" -eq 0 ] && [ "$(tail -n 1 "$TEST_TMPDIR/ci.txt")" = "ALL TLA CHECKS PASS" ]
""".format(
        py = _runfiles_path(py.interpreter.short_path).rsplit("/", 1)[0],
        java = java_bin,
        release = release,
        archives = " ".join(([release] if release else []) + translators.values()),
        translators = "".join(['export %s="$S/%s"\n' % kv for kv in translators.items()]),
        tla = _runfiles_path(ctx.file.tla2tools.short_path),
        home = _runfiles_path(_home_of(ctx.files.use_home, short = True)) if ctx.attr.use_home else "",
        only = " ".join(ctx.attr.only),
        skip = " ".join(ctx.attr.skip),
    ), is_executable = True)
    files = ctx.files.data + ctx.files.use_home + ctx.files.use_release + ctx.files.translator + ctx.files.translator_e1 + [py.interpreter, ctx.file.tla2tools]
    return [DefaultInfo(executable = script, runfiles = ctx.runfiles(files = files, transitive_files = depset(transitive = [java.files, py.files])))]

tla_ci_test = rule(
    implementation = _tla_ci_test_impl,
    test = True,
    attrs = {
        "data": attr.label_list(allow_files = True),
        # The USE home whose jars the steps run, or none for steps that do not run USE.
        "use_home": attr.label(),
        "only": attr.string_list(),
        "skip": attr.string_list(),
        "tla2tools": attr.label(default = "@tla2tools//file", allow_single_file = True),
        # The USE release and the two older translators, or none for steps that do not read them. A step that needs
        # one that its test does not name fails.
        "use_release": attr.label(),
        "translator": attr.label(),
        "translator_e1": attr.label(),
    },
    toolchains = ["@bazel_tools//tools/jdk:runtime_toolchain_type", "@rules_python//python:toolchain_type"],
)

def tlc_chunk(name, **kwargs):
    """One steps chunk: the shape name, a macro over the test rule (rule names of tests end in _test)."""
    tlc_chunk_test(name = name, **kwargs)
