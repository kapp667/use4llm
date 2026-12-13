#!/bin/bash
# Usage: run.sh <checkout> <model.use> <script.cmd> <out>; runs the USE shell of <checkout> on the script.
S=$SCRATCH
source $S/s3env.sh
java -jar $1/bazel-bin/use-assembly/use_home/lib/use-gui.jar -H=$USE_RELEASE -nogui -nr $2 $3 < /dev/null > $4 2>&1
echo "$4 exit=$?"
