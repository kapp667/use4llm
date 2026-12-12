"""module_policy: the validation targets of a module. Hand-written.

`module_policy(name, lib, ...)` declares, for one module:

- `module-info.class` (when `jpms_srcs` is set): javac compiles the module's main sources, with its
  srcjars, on the module path and keeps `module-info.class`. The library takes it as a resource, so
  it lands at the jar root (Maven layout, https://bazel.build/versions/8.4.2/reference/be/java).
- `checkstyle` (when `checkstyle_config` is set): Checkstyle 10.21.1 from the locked `checkstyle_all`
  download, on the main sources.
- `name` (the policy): compares the runtime classpath of `lib` and the test classpath of `test_lib`
  with the coordinates the model gives, both ways. The runtime side is `lib`'s transitive runtime
  jars, so a neverlink `:provided` contributes nothing. The test side is the full compile jars and
  the runtime jars of `test_lib`, which keep provided jars as Maven's test classpath does.

The validations run on every build of the module: the `_validation` output group of `policy` holds
them, and the default outputs of `policy` include them.
"""

load("@rules_java//java/common:java_common.bzl", "java_common")
load("@rules_java//java/common:java_info.bzl", "JavaInfo")
load("@rules_java//java/common:java_plugin_info.bzl", "JavaPluginInfo")

def _jpms_impl(ctx):
    jdk = ctx.attr._jdk[java_common.JavaRuntimeInfo]
    jars = depset(transitive = [d[JavaInfo].transitive_runtime_jars for d in ctx.attr.module_deps] +
                              [d[JavaInfo].full_compile_jars for d in ctx.attr.module_deps])
    procs = depset(transitive = [p[JavaPluginInfo].plugins.processor_jars for p in ctx.attr.plugins])
    # The Maven layout rule of java_library resources puts a file under src/main/resources at the jar root.
    out = ctx.actions.declare_file("src/main/resources/module-info.class")
    srcs = [f for f in ctx.files.srcs if f.extension == "java"]
    srcjars = [f for f in ctx.files.srcs if f.extension == "srcjar"]
    args = ctx.actions.args()
    args.add(out)
    args.add(jdk.java_home)
    args.add_joined(procs, join_with = ":", omit_if_empty = False)
    args.add_all(jars, before_each = "-j")
    # A module of this build puts its own descriptor on the module path, so a jar that lacks it (the release
    # check reports that) does not fail the descriptor of a module that requires it.
    for d in ctx.files.descriptors:
        pkg = d.path[:-len("/src/main/resources/module-info.class")]
        jar = pkg + "/lib" + pkg.split("/")[-1] + ".jar"
        for j in jars.to_list():
            if j.path == jar:
                args.add("-u", j)
                args.add(d)
    args.add_all(srcjars, before_each = "-s")
    args.add_all(srcs)
    ctx.actions.run_shell(
        inputs = depset(srcs + srcjars + ctx.files.descriptors, transitive = [jars, procs, jdk.files]),
        outputs = [out],
        arguments = [args],
        mnemonic = "JpmsCheck",
        progress_message = "Checking the module descriptor of %{label}",
        command = r"""set -eu
out=$1; jh=$2; pp=$3; shift 3
t=$(mktemp -d); mkdir -p "$t/mp" "$t/src" "$t/out"
files=()
while [ $# -gt 0 ]; do
  case $1 in
    -j) n=$(basename "$2"); n=${n#processed_}; n=${n#header_}; ln -sf "$PWD/$2" "$t/mp/$n"; shift 2 ;;
    -s) (cd "$t/src" && "$OLDPWD/$jh/bin/jar" xf "$OLDPWD/$2"); shift 2 ;;
    -u) n=$(basename "$2"); n=${n#processed_}; n=${n#header_}; rm -f "$t/mp/$n"; cp "$2" "$t/mp/$n"
        mkdir -p "$t/mi"; cp "$3" "$t/mi/module-info.class"; "$jh/bin/jar" uf "$t/mp/$n" -C "$t/mi" module-info.class; shift 3 ;;
    *) files+=("$1"); shift ;;
  esac
done
while IFS= read -r f; do files+=("$f"); done < <(find "$t/src" -name '*.java')
proc=(-proc:none); [ -n "$pp" ] && proc=(-processorpath "$pp")
# Only the modules the descriptor requires are observable, as Maven puts only those on the module path.
mi=$(printf '%s\n' "${files[@]}" | grep '/module-info\.java$')
mods=$(sed -n 's/^[[:space:]]*requires[[:space:]]\{1,\}\(static[[:space:]]\{1,\}\|transitive[[:space:]]\{1,\}\)*\([A-Za-z0-9_.]*\)[[:space:]]*;.*/\2/p' "$mi" | tr '\n' ',' | sed 's/,$//')
# An automatic module the descriptor does not require goes on the class path, as Maven places it.
mkdir -p "$t/cp"
mkdir -p "$t/desc"
for j in "$t/mp"/*.jar; do "$jh/bin/jar" --describe-module --file "$j" > "$t/desc/$(basename "$j").txt" 2>/dev/null || true; done
# The modules that explicit modules require join the closure, as Maven resolves it.
mods="$mods,$(cat "$t/desc"/*.txt | sed -n 's/^requires \([A-Za-z0-9_.]*\).*/\1/p' | sort -u | tr '\n' ',' | sed 's/,$//')"
for j in "$t/mp"/*.jar; do
  m=$(sed -n 's/^\([A-Za-z0-9_.]*\)\(@[^ ]*\)\{0,1\} automatic$/\1/p' "$t/desc/$(basename "$j").txt")
  if [ -n "$m" ] && ! printf ',%s,' "$mods" | grep -q ",$m,"; then mv "$j" "$t/cp/"; fi
done
cp_jars=$(find "$t/cp" -name '*.jar' | tr '\n' ':')
"$jh/bin/javac" --release 21 -encoding UTF-8 -nowarn -d "$t/out" --module-path "$t/mp" --class-path "${cp_jars%:}" "${proc[@]}" "${files[@]}"
cp "$t/out/module-info.class" "$out"
""",
    )
    return [DefaultInfo(files = depset([out])), OutputGroupInfo(_validation = depset([out]))]

jpms_module_info = rule(
    implementation = _jpms_impl,
    attrs = {
        "srcs": attr.label_list(allow_files = [".java", ".srcjar"]),
        "descriptors": attr.label_list(allow_files = [".class"], doc = "The module-info.class of the jpms modules this one requires."),
        "module_deps": attr.label_list(providers = [JavaInfo]),
        "plugins": attr.label_list(providers = [JavaPluginInfo]),
        "_jdk": attr.label(default = "@rules_java//toolchains:current_java_runtime", providers = [java_common.JavaRuntimeInfo]),
    },
)

def _checkstyle_impl(ctx):
    jdk = ctx.attr._jdk[java_common.JavaRuntimeInfo]
    out = ctx.actions.declare_file(ctx.label.name + ".ok")
    ctx.actions.run_shell(
        inputs = depset(ctx.files.srcs + [ctx.file.config, ctx.file.jar], transitive = [jdk.files]),
        outputs = [out],
        arguments = [jdk.java_home, ctx.file.jar.path, ctx.file.config.path, out.path] + [f.path for f in ctx.files.srcs],
        mnemonic = "Checkstyle",
        progress_message = "Running Checkstyle on %{label}",
        command = r"""set -eu
jh=$1; jar=$2; cfg=$3; out=$4; shift 4
"$jh/bin/java" -jar "$jar" -c "$cfg" "$@"
touch "$out"
""",
    )
    return [DefaultInfo(files = depset([out])), OutputGroupInfo(_validation = depset([out]))]

checkstyle_check = rule(
    implementation = _checkstyle_impl,
    attrs = {
        "srcs": attr.label_list(allow_files = [".java"]),
        "config": attr.label(allow_single_file = True),
        "jar": attr.label(allow_single_file = True, default = "@checkstyle_all//file"),
        "_jdk": attr.label(default = "@rules_java//toolchains:current_java_runtime", providers = [java_common.JavaRuntimeInfo]),
    },
)

def _norm(f):
    """The path of a jar, with the names of its compile-time views undone: a header jar (`header_`) and an
    interface jar (`-ijar`) stand for the jar they were made from."""
    b = f.basename
    if b.startswith("header_"):
        b = b[len("header_"):]
    if b.endswith("-ijar.jar"):
        b = b[:-len("-ijar.jar")] + ".jar"
    return f.dirname + "/" + b

def _coord(f, local_jars):
    """The Maven coordinate of a jar. A jar of a Maven repository has its group, artifact and version in
    its path (the layout of rules_jvm_external). A jar of this workspace is named by `local_jars`. Any
    other jar is named `unmapped`, so the check fails on it and never passes it in silence."""
    p = _norm(f)
    i = p.find("/external/")
    if i >= 0 or p.startswith("external/"):
        # external/<repo>/<group path>/<artifact>/<version>/<file>, after the repository's own v1/https/... prefix
        rest = (p[i + len("/external/"):] if i >= 0 else p[len("external/"):]).split("/", 1)[1]
        if "/maven2/" in rest:
            rest = rest.split("/maven2/", 1)[1]
        parts = rest.split("/")
        return ".".join(parts[:-3]) + ":" + parts[-3] + ":" + parts[-2]
    for k, v in local_jars.items():
        if p == k or p.endswith("/" + k):
            return v
    return "unmapped:" + p

# Compares the coordinates of one classpath with the model's list, both ways. `grep -vxFf` is the set
# difference of the two sorted lists: it needs no `comm`, which the CI PATH does not carry.
_COMPARE = r"""set -eu
kind=$1; out=$2; shift 2
exp=$(mktemp); act=$(mktemp); res=$(mktemp); allow=$(mktemp); hide=$(mktemp)
: > "$exp"; : > "$act"; : > "$allow"; : > "$hide"
while [ $# -gt 0 ]; do
  case $1 in
    -e) printf '%s\n' "$2" >> "$exp"; shift 2 ;;
    -a) printf '%s\n' "$2" >> "$act"; shift 2 ;;
    -x) printf '%s\n' "$2" >> "$allow"; shift 2 ;;
    -h) printf '%s\n' "$2" >> "$hide"; shift 2 ;;
    *) echo "classpath check: bad argument $1" >&2; exit 2 ;;
  esac
done
# The provided coordinates of the dependencies are not on this classpath, as Maven's scope rules have them.
grep -vxFf "$hide" "$act" > "$act.kept" || true
mv "$act.kept" "$act"
sort -u -o "$exp" "$exp"; sort -u -o "$act" "$act"
grep -vxFf "$act" "$exp" | sed "s/^/missing on $kind classpath: /" > "$res" || true
grep -vxFf "$exp" "$act" | grep -vxFf "$allow" | sed "s/^/extra on $kind classpath: /" >> "$res" || true
if [ -s "$res" ]; then cat "$res" >&2; exit 1; fi
touch "$out"
"""

def _is_own(f, owns):
    """True for the jar of a library of this target. A library's jar is on its own runtime closure, and the
    model's list never names the module or its test library."""
    for o in owns:
        if _norm(f).endswith(o):
            return True
    return False

def _classpath_check_impl(ctx):
    local = ctx.attr.local_jars
    # A test-only module has no library, so its policy compares the test classpath alone (spec B7).
    owns = []
    if ctx.attr.lib:
        owns.append("/" + ctx.attr.lib.label.package + "/lib" + ctx.attr.lib.label.name + ".jar")
    if ctx.attr.test_lib:
        owns.append("/" + ctx.attr.test_lib.label.package + "/lib" + ctx.attr.test_lib.label.name + ".jar")
    outs = []
    # An optional dep of the module is on its Maven runtime classpath and off Bazel's: it is neverlink (A16).
    runtime = [c for c in ctx.attr.runtime_classpath if c.rsplit(":", 1)[0] not in ctx.attr.optional]
    checks = [("runtime", ctx.attr.lib, runtime)] if ctx.attr.lib else []
    if ctx.attr.test_lib:
        checks.append(("test", ctx.attr.test_lib, ctx.attr.test_classpath))
    for kind, target, expected in checks:
        info = target[JavaInfo]
        if kind == "runtime":
            jars = info.transitive_runtime_jars
        else:
            # Maven's test classpath has the provided jars too, and the neverlink wrapper keeps them off the runtime:
            # the compile-time view carries them.
            jars = depset(transitive = [info.transitive_compile_time_jars, info.transitive_runtime_jars])
        out = ctx.actions.declare_file(ctx.label.name + "." + kind + ".ok")
        outs.append(out)
        args = ctx.actions.args()
        args.add(kind)
        args.add(out)
        args.add_all(expected, before_each = "-e")
        coords = [_coord(f, local) for f in jars.to_list() if not _is_own(f, owns)]
        args.add_all(coords, before_each = "-a")
        if kind == "runtime":
            args.add_all(ctx.attr.runtime_extra, before_each = "-x")
        else:
            args.add_all(ctx.attr.test_hidden, before_each = "-h")
        ctx.actions.run_shell(
            inputs = jars,
            outputs = [out],
            arguments = [args],
            command = _COMPARE,
            mnemonic = "ClasspathCheck",
            progress_message = "Comparing the " + kind + " classpath of %{label}",
        )
    validations = ctx.attr.validations
    return [
        DefaultInfo(files = depset(outs, transitive = [v[DefaultInfo].files for v in validations])),
        OutputGroupInfo(_validation = depset(outs, transitive = [v[OutputGroupInfo]._validation for v in validations])),
    ]

_classpath_check = rule(
    implementation = _classpath_check_impl,
    attrs = {
        "lib": attr.label(providers = [JavaInfo]),
        "test_lib": attr.label(providers = [JavaInfo]),
        "runtime_classpath": attr.string_list(),
        "optional": attr.string_list(doc = "Coordinates (group:artifact) of the optional deps of the module."),
        "test_classpath": attr.string_list(),
        "test_hidden": attr.string_list(doc = "Coordinates of the provided deps of the modules this one depends on: not on this test classpath."),
        "runtime_extra": attr.string_list(doc = "Extra runtime coordinates the model allows: a coordinate Bazel's runtime closure carries and Maven's does not."),
        "local_jars": attr.string_dict(),
        "validations": attr.label_list(providers = [OutputGroupInfo]),
    },
)

def _processor_path_impl(ctx):
    return [DefaultInfo(files = ctx.attr.plugin[JavaPluginInfo].plugins.processor_jars)]

processor_path = rule(
    implementation = _processor_path_impl,
    doc = "The processor path of a java_plugin with its transitive jars: what javac gets with --processorpath.",
    attrs = {
        "plugin": attr.label(mandatory = True, providers = [JavaPluginInfo]),
    },
)

def module_policy(name, lib = None, test_lib = None, jpms_srcs = None, jpms_plugins = [], jpms_descriptors = [], module_deps = [], runtime_classpath = [], test_classpath = [], optional = [], runtime_extra = [], test_hidden = [], checkstyle_config = None, checkstyle_srcs = [], local_jars = {}):
    validations = []
    if jpms_srcs != None:
        # The library names this target as its resource (`:module-info.class`): the generator keeps the name.
        jpms_module_info(
            name = "module-info.class",
            srcs = jpms_srcs,
            descriptors = jpms_descriptors,
            module_deps = module_deps,
            plugins = jpms_plugins,
            visibility = ["//visibility:public"],
        )
        validations.append(":module-info.class")
    if checkstyle_config != None:
        checkstyle_check(name = "checkstyle", srcs = checkstyle_srcs, config = checkstyle_config)
        validations.append(":checkstyle")
    _classpath_check(
        name = name,
        testonly = test_lib != None,
        lib = lib,
        test_lib = test_lib,
        runtime_classpath = runtime_classpath,
        optional = optional,
        test_classpath = test_classpath,
        runtime_extra = runtime_extra,
        test_hidden = test_hidden,
        local_jars = local_jars,
        validations = validations,
    )

def _resource_copy_impl(ctx):
    out = ctx.actions.declare_file("src/main/resources/" + ctx.file.src.basename)
    ctx.actions.symlink(output = out, target_file = ctx.file.src)
    return [DefaultInfo(files = depset([out]))]

resource_copy = rule(
    implementation = _resource_copy_impl,
    doc = "A file of the package, at the Maven resource path src/main/resources/<name>: a java_library takes it at the jar root.",
    attrs = {
        "src": attr.label(mandatory = True, allow_single_file = True),
    },
)
