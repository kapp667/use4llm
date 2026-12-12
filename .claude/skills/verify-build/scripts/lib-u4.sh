# shellcheck shell=bash
# Shared by the release journeys (the U4 entries-*.sh and tests-zip-plugin-jar-source.sh). Source it;
# do not run it. It adds to lib-u3.sh, which sources lib-u2.sh and lib.sh. Each journey plants one
# fault in the clone, runs the command a user would run, asserts the exit status and the failure
# text, then shows that the clean tree passes.
# The release zip is built by rules_pkg, whose zip builder is a script that needs `env`, `python3`
# and the standard tools. The CI PATH of lib-u2.sh has no python3, so a build of the zip runs with
# `bzt`, or with $CUT:/usr/bin:/bin as `repro` does, and never with `bz`.
. "$(dirname "${BASH_SOURCE[0]}")/lib-u3.sh"
ZIP=bazel-bin/use-assembly/use-7.5.0-use-bin.zip
REPRO=plugins/docs/bazel-migration/run/checks/reproducible.sh
# plant <python source>: runs it in the clone with the host python3; the source edits files and exits
# non-zero when its pattern is absent. The fault is then committed in the clone.
plant() {
  (cd "$TREE" && python3 -I -c "$1") || die "the plant found nothing to edit: the file layout differs from this script's"
  changed; commit_fault
}
# repro: reproducible.sh builds the zip twice, from two exports of HEAD, each with its own output
# root and disk cache, and compares the two zips. It keeps export a on disk while it builds b, and a
# cold build of the zip writes about 2.5 GB (output root 2 GB, disk cache 0.5 GB). With the 1.5 GB
# of the clone's own output root, two kept builds need more than the 5 GB of a small host, and build
# b then dies with "No space left on device". The build command copies the zip out, shuts its server
# down and deletes its output root and disk cache, so one cold build is on disk at a time. The copy
# keeps the zip name, which the failure text of reproducible.sh shows.
repro() {
  printf '%s\n' '#!/usr/bin/env bash' 'set -e' \
    "b() { env PATH='$CUT:/usr/bin:/bin' '$BZK' --output_user_root=\"\$PWD/.bz\" \"\$@\"; }" \
    "b build --config=ci --disk_cache=\"\$PWD/.dc\" //use-assembly:release_zip" \
    "cp -L $ZIP ${ZIP##*/}" \
    'b shutdown' 'chmod -R u+w .bz' 'rm -rf .bz .dc' > "$WORK/build.sh"
  run bash -c "cd '$TREE' && env PATH='$CUT:/usr/bin:/bin' bash $REPRO ${ZIP##*/} -- bash $WORK/build.sh"
}
