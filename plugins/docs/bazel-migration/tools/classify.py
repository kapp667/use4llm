import json, sys
d = json.load(open(sys.argv[1]))
def cls(mod, pa, goal, eid):
    if pa == 'maven-clean-plugin': return 'D', 'Bazel owns its output tree; no target/ to clean'
    if pa == 'maven-install-plugin': return 'D', 'no local-repository install; Bazel targets depend on targets'
    if pa == 'maven-deploy-plugin': return 'D', 'no publication to a Maven repository (owner, plan item 11)'
    if pa == 'maven-site-plugin': return 'D', 'no Maven site is built or published'
    if pa == 'maven-enforcer-plugin' and eid == 'enforce-plugins': return 'D', 'plugin-version rules have no object once Maven plugins are gone; .bazelversion and MODULE.bazel.lock pin the tools'
    if pa == 'maven-enforcer-plugin': return 'D', 'Maven/JDK version, dynamic versions, repositories, duplicate deps: replaced by .bazelversion, the java toolchain flags and maven_install.json'
    if pa == 'maven-compiler-plugin':
        if mod == 'use-gui' and goal == 'compile': return 'R', 'Lombok java_plugin; must run outside Turbine (prototype gap)'
        if mod == 'use-plugin-tla' and goal == 'compile': return 'R', 'Error Prone 2.41.0 pinned: custom java_toolchain (Bazel bundles its own Error Prone)'
        if mod in ('use-core', 'use-gui') and goal == 'compile': return 'R', 'module-info.java: Bazel compiles on the class path, so the JPMS check needs its own action'
        return 'G', 'java_library / java_test srcs, deps and javacopts from the effective POM'
    if pa == 'maven-resources-plugin' and eid.startswith('default'): return 'G', 'resources = glob(src/*/resources)'
    if pa == 'maven-resources-plugin': return 'R', 'use_home macro: lays out etc/, oclextensions/, lib/ for a USE home (shared with dependency:copy use-home-lib)'
    if pa == 'build-helper-maven-plugin': return 'G', 'extra source/resource roots become globs of the same target'
    if pa == 'maven-jar-plugin' and goal == 'test-jar': return 'D', 'no consumer: no POM depends on type test-jar and no script reads TlaPlugin-tests.jar (git grep)'
    if pa == 'maven-jar-plugin':
        if mod == 'use-plugin-tla': return 'G', 'java_binary deploy jar with deploy_manifest_lines and deploy_env, as the prototype did'
        return 'G', 'java_library output jar'
    if pa == 'maven-surefire-plugin':
        return 'G', 'java_test (JUnit 4) or java_junit5_test (contrib_rules_jvm); includes/excludes, properties and env from the POM'
    if pa == 'maven-failsafe-plugin':
        return 'R', 'one IT macro: maps systemPropertyVariables paths to data deps (rlocation); runs against the assembled zip'
    if pa == 'maven-antrun-plugin': return 'R', 'gpart concat genrule; the six concat lists are data in the antrun XML, so they can be generated'
    if pa == 'antlr3-maven-plugin': return 'R', 'ANTLR 3.5.3 genrule to a srcjar (prototype: 50 lines)'
    if pa == 'maven-assembly-plugin' and mod == 'use-gui': return 'G', 'java_binary main_class + deploy_manifest_lines Class-Path ../lib/ gives the jar-with-dependencies'
    if pa == 'maven-assembly-plugin': return 'R', 'assembly.xml to rules_pkg pkg_zip (10 fileSets/dependencySets)'
    if pa == 'license-maven-plugin': return 'R', 'THIRD-PARTY.txt from the POM licenses of maven_install artifacts; no rules_jvm_external equivalent found'
    if pa == 'maven-dependency-plugin':
        if eid == 'bundle-trunk-lib': return 'R', 'merge the 7 trunk/lib jars into the plugin jar (java_binary deploy jar of java_import, or a merge rule)'
        if eid == 'use-home-lib': return 'R', 'use_home macro (see resources copy-resources)'
        if eid == 'copy-bundled-plugins': return 'R', 'part of the pkg_zip assembly'
        if eid == 'copy-junit': return 'G', 'data dep on the maven_install junit and hamcrest jars'
        if eid == 'unpack-distribution': return 'R', 'unpacked distribution tree for ITs: depend on the pkg tree instead of unzip'
    if pa == 'download-maven-plugin': return 'G', 'http_jar / http_archive with url and sha256 copied from the POM'
    if pa == 'maven-checkstyle-plugin': return 'R', 'checkstyle_test of contrib_rules_jvm, or a small rule; config path from the POM'
    if pa == 'exec-maven-plugin' and eid == 'gate': return 'R', 'sh_test running gate.sh with declared data'
    if pa == 'exec-maven-plugin': return 'G', 'git archive + tar of upstream commit af444c4 (an ancestor of useocl/use main): http_archive of the GitHub tarball with sha256; the sandbox hides .git, so git archive cannot stay'
    return '?', 'unclassified'
rows = []
for m in d:
    for e in m['execs']:
        pa = e['plugin'].split(':')[1]
        b, why = cls(m['a'], pa, e['goal'], e['id'])
        rows.append((m['a'], pa, e['goal'], e['phase'], e['id'], b, why))
with open(sys.argv[2], 'w') as f:
    f.write('module\tplugin\tgoal\tphase\tid\tbin\treason\n')
    for r in rows: f.write('\t'.join(r) + '\n')
from collections import Counter
print('total', len(rows), Counter(r[5] for r in rows))
for r in rows:
    if r[5] in ('?',): print(r)
c = Counter((r[5], r[1], r[2], r[4]) for r in rows)
for k, v in sorted(c.items()): print(v, *k)
