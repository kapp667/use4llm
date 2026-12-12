#!/usr/bin/env bash
# Bazel stages of verify-tla-plugin-steps (prototype P13): one action per chunk and stage, so that Bazel's own
# action cache decides which chunks go to TLC. See prototypes/p13-bazel/STEP-B.md.
#   bazel_chunk.sh use <k> <out> <use-gui deploy jar> <plugin jar> <home file>...
#   bazel_chunk.sh tlc <k> <out> <tla2tools.jar> <USE stage file>
#   bazel_chunk.sh gather <verdict file>...
set -euo pipefail
check=$(dirname "$0")/steps_check.py
case $1 in
use)
	k=$2 out=$3 gui=$4 plugin=$5
	shift 5
	home=$(mktemp -d)/use-home
	mkdir -p "$home/lib/plugins"
	cp "$gui" "$home/lib/use-gui.jar"
	for f in "$@"; do
		rel=${f#*src/main/resources/}
		mkdir -p "$home/$(dirname "$rel")"
		cp "$f" "$home/$rel"
	done
	exec python3 -I "$check" use "$k" "$home" "$plugin" "$out"
	;;
tlc) exec python3 -I "$check" tlc "$2" "$4" "$5" "$3" ;;
gather)
	shift
	exec python3 -I "$check" gather "$@"
	;;
*)
	echo "unknown stage: $1" >&2
	exit 2
	;;
esac
