#!/usr/bin/env bash
# Gather the TLA+ reference material for the tla-reviewer agent.
# Usage: ci/tla-refs.sh <out dir>   (needs $TLA2TOOLS, the pinned tla2tools.jar)
# The standard modules come from the pinned jar, so they match the tools the checks run.
# The documents are fetched when the network allows it; a failed fetch is reported, not fatal.
set -u
out="${1:?usage: tla-refs.sh <out dir>}"
: "${TLA2TOOLS:?set TLA2TOOLS to the pinned tla2tools.jar}"
mkdir -p "$out/modules" "$out/docs"
unzip -q -o -j "$TLA2TOOLS" 'tla2sany/StandardModules/*.tla' -d "$out/modules"
echo "modules: $(ls "$out/modules" | wc -l) from $(sha256sum "$TLA2TOOLS" | cut -c1-12)"
while read -r name url; do
	[ -z "$name" ] && continue
	if curl -fsSL --max-time 60 -o "$out/docs/$name" "$url"; then
		echo "fetched $name $(sha256sum "$out/docs/$name" | cut -c1-12)"
		command -v pdftotext >/dev/null && pdftotext -layout "$out/docs/$name" "$out/docs/${name%.pdf}.txt"
	else
		echo "MISSING $name ($url)"
	fi
done <<'EOF'
specifying-systems.pdf https://lamport.azurewebsites.net/tla/book-02-08-08.pdf
pluscal-c-manual.pdf https://lamport.azurewebsites.net/tla/c-manual.pdf
tla-summary.pdf https://lamport.azurewebsites.net/tla/summary-standalone.pdf
current-tools.pdf https://lamport.azurewebsites.net/tla/current-tools.pdf
EOF
