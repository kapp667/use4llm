"""module_policy: the per-module policy target of the generated BUILD files.

Hand-written. U1 carries the Maven facts of each module here (the runtime and test classpaths, the
module dependencies, the Checkstyle configuration). U2 attaches the JPMS and Checkstyle checks."""

def module_policy(name, lib, test_lib = None, jpms_srcs = None, module_deps = [], runtime_classpath = [], test_classpath = [], checkstyle_config = None):
    native.filegroup(
        name = name,
        srcs = [lib] + ([test_lib] if test_lib else []),
        testonly = test_lib != None,
    )
