#!/usr/bin/env bash
# Journey: features/error-prone.md#dump-without-param-files
# Claim: A13d: a dump taken without --include_param_files is never a pass
# Usage: CHECKOUT=<committed checkout> ep-aquery-no-param-files.sh   (exit 0: the fault is refused as stated)
HERE=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
. "$HERE/lib-u2.sh"
setup
build_ok //plugins/TlaPlugin:TlaPlugin
run bash -c "cd '$TREE' && env PATH='$CUT' '$BZK' --output_user_root='$ROOT/bazel' aquery --config=ci --output=jsonproto 'mnemonic(Javac, //...)' > '$WORK/dump.json'"
expect_rc 0 "aquery dump"
# Measured at the U2 head: VanillaJavaBuilder's Javac actions carry their whole command line, with no
# param file, so a dump taken without --include_param_files hides nothing. The fault is a command line
# that names a param file whose contents the dump lacks.
python3 -I - "$WORK/dump.json" <<'PY'
import json, sys
d = json.load(open(sys.argv[1]))
a = [x for x in d["actions"] if "paramFiles" not in x][0]
a["arguments"].append("@bazel-out/k8-fastbuild/bin/x.params")
json.dump(d, open(sys.argv[1], "w"))
PY
run bz run --config=ci //build:ep_aquery -- "$WORK/dump.json"; expect_rc 1 "ep_aquery on a dump whose command names a param file it lacks"
expect_text 'dump has no param file contents'
ok "refused as stated"
echo "PASS: ep-aquery-no-param-files"
