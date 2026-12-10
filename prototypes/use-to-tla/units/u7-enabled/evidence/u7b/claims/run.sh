#!/usr/bin/env bash
# run.sh <use-gui.jar> <model> <cmd>: run USE on a model and a command file, print the transcript.
java -Djava.awt.headless=true -jar "$1" -H="$USE_RELEASE" -nogui -nr "$2" "$3" </dev/null 2>&1 | grep -v '^Picked up'
