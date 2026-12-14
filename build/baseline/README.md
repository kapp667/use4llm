The files here are the frozen output of the last Maven CI run, workflow run 48849176616 of commit 6c5dd2ca.
Later units compare the Bazel build with them: `entries/` holds the sorted jar entry lists, and `tests/` holds the normalized result of every Maven test case, one line per case.
The release zip list comes from a local Maven package build of the same tree, because the CI artifact holds no zip.
The use-gui.jar list is compressed with `gzip -9n`, because the jar bundles its dependencies; read it with `zcat`.
