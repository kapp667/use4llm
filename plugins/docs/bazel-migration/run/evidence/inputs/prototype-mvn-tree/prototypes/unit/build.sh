#!/usr/bin/env bash
set -eu
# Planted fault: one Maven call in a prototype script.
mvn -B -q package
