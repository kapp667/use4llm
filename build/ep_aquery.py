"""The Error Prone check of the Javac actions in an aquery dump (U2 spec A12, A13).

Usage: `bazel run //build:ep_aquery -- DUMP.json`, where the dump is
`bazel aquery --config=ci --include_param_files --output=jsonproto 'mnemonic(Javac, //...)'`.

The modules with `errorprone = true` in generated/expected.json must each have a Javac action that
carries the plugin argument as one string, the locked processor path, and the full JavaBuilder, which
enforces strict Java deps. The JavaBuilder runs its embedded Error Prone (2.50.0 today, issue #200); the
locked jars on the processor path only let javac find the plugin. Each other action must carry no Error
Prone plugin, and no -Werror unless its module asks for it. A dump without the contents of a param file is
refused, never passed. Exit 0 when every check passes, exit 1 with one `ep_aquery:` line per problem
otherwise.
"""
import json
import os
import re
import sys

EXPECTED = os.path.join(os.path.dirname(os.path.abspath(__file__)), "generated", "expected.json")
PLUGIN = "-Xplugin:ErrorProne"
BUILDER = "JavaBuilder_deploy.jar"


def label_of(path):
    return f"//{path}:{os.path.basename(path)}"


def options_of(action):
    """The command line and the param file options of one action, as javac receives them."""
    cmd = action["arguments"]
    if "paramFiles" in action:
        return cmd + action["paramFiles"][0]["arguments"]
    return cmd


def check_action(label, action, mod):
    """Problems of one Javac action. `mod` is the expected.json entry of the module, or None."""
    cmd = action["arguments"]
    if "paramFiles" not in action and any(x.startswith("@") for x in cmd):
        return [f"{label}: dump has no param file contents"]
    args = options_of(action)
    if mod is None or not mod["errorprone"]:
        problems = []
        if any(PLUGIN in x for x in args):
            problems.append(f"{label}: ep_off action carries {PLUGIN}")
        if "-Werror" in args and not (mod and "-Werror" in mod["javacopts"]):
            problems.append(f"{label}: action carries -Werror its module does not ask for")
        return problems

    problems = []
    builders = [os.path.basename(x) for x in cmd if os.path.basename(x).endswith("JavaBuilder_deploy.jar")]
    if builders != [BUILDER]:
        problems.append(f"{label}: javac builder {', '.join(builders) or 'none'}, expected {BUILDER}")
    # The plugin argument is one string: split into tokens, javac sees the -Xep options as separate options.
    plugin = [x for x in args if x.startswith(PLUGIN + " ")]
    if not plugin:
        problems.append(f"{label}: ep_on action carries no -Xplugin:ErrorProne as one argument")
    elif plugin != [o for o in mod["javacopts"] if o.startswith(PLUGIN)]:
        problems.append(f"{label}: the -Xplugin:ErrorProne argument differs from expected.json")
    for opt in mod["javacopts"]:
        if not opt.startswith(PLUGIN) and opt not in args:
            problems.append(f"{label}: action lacks {opt}")
    # Bazel names each processor jar in --processorpath as processed_<artifactId>-<version>.jar.
    text = " ".join(args)
    for coord in mod["ep_path"]:
        ga, want = coord.rsplit(":", 1)
        artifact = ga.split(":")[1]
        found = re.findall(re.escape("processed_" + artifact) + r"-([^/\s]+?)\.jar", text)
        if not found:
            problems.append(f"{label}: {artifact} {want} is missing from --processorpath")
        problems += [f"{label}: {artifact} {v}, expected {want}" for v in found if v != want]
    return problems


def main(argv):
    if len(argv) != 2:
        print("usage: ep_aquery DUMP.json", file=sys.stderr)
        return 2
    with open(argv[1]) as f:
        dump = json.load(f)
    with open(EXPECTED) as f:
        modules = json.load(f)["modules"]
    by_label = {label_of(path): mod for path, mod in modules.items()}
    labels = {t["id"]: t["label"] for t in dump.get("targets", [])}
    problems, seen = [], set()
    for action in dump.get("actions", []):
        if action.get("mnemonic") != "Javac":
            continue
        label = labels.get(action.get("targetId"), "?")
        seen.add(label)
        problems += check_action(label, action, by_label.get(label))
    for label, mod in by_label.items():
        if mod["errorprone"] and label not in seen:
            problems.append(f"{label}: no Javac action in the dump")
    for p in problems:
        print(f"ep_aquery: {p}")
    if problems:
        return 1
    print(f"ep_aquery: {len(seen)} Javac labels checked")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
