#!/usr/bin/env bash
# Experiment 4: two builds from two empty output bases give identical jars.
. "$(dirname "$0")/common.sh"
J="//plugins/TlaPlugin:TlaPlugin_deploy.jar //use-core:use_core //use-gui:use_gui_deploy.jar"
log=$(mktemp)
for r in c d; do
	step "4.$r cold build from an empty output base"
	rm -rf "$FRESH/$r"
	start=$(date +%s)
	bz "$FRESH/$r" build $J >"$log" 2>&1; echo "exit $? wall $(( $(date +%s) - start )) s"; digest "$log"
	bin=$(bz "$FRESH/$r" info bazel-bin 2>/dev/null)
	(cd "$bin" && sha256sum plugins/TlaPlugin/TlaPlugin_deploy.jar use-core/libuse_core.jar use-gui/use_gui_deploy.jar) | tee "$FRESH/$r.sha"
	mkdir -p "$FRESH/$r-jars" && cp "$bin/plugins/TlaPlugin/TlaPlugin_deploy.jar" "$bin/use-core/libuse_core.jar" "$FRESH/$r-jars/"
	bz "$FRESH/$r" shutdown; rm -rf "$FRESH/$r"
done
step "4.e compare"
if diff "$FRESH/c.sha" "$FRESH/d.sha"; then echo "IDENTICAL: all three jars"; else echo "DIFFERENT"; fi
unzip -l "$FRESH/c-jars/TlaPlugin_deploy.jar" | sed -n '4,6p'
unzip -p "$FRESH/c-jars/TlaPlugin_deploy.jar" META-INF/MANIFEST.MF
rm -rf "$FRESH/c-jars" "$FRESH/d-jars" "$FRESH/c.sha" "$FRESH/d.sha" "$log"
