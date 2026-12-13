#!/bin/bash
# build.sh: fixes the MMPrintVisitor import once, then builds the tried jar
W=$SCRATCH/u2/work
cd $W/use
[ -f $W/base.jar ] || cp bazel-bin/use-assembly/use_home/lib/use-gui.jar $W/base.jar
python3 - <<'EOF'
p='$SCRATCH/u2/work/use/use-core/src/main/java/org/tzi/use/uml/mm/MMPrintVisitor.java'
s=open(p,newline='').read()
if 'import org.tzi.use.uml.ocl.expr.Expression;' not in s:
    s=s.replace('import org.tzi.use.uml.ocl.expr.ExpressionPrintVisitor;','import org.tzi.use.uml.ocl.expr.Expression;\nimport org.tzi.use.uml.ocl.expr.ExpressionPrintVisitor;',1)
    open(p,'w',newline='').write(s)
EOF
bazel build //use-assembly:use_home 2>&1 | grep -v "Picked up" | grep "ERROR\|error:\|warning(" | head -20
ls -la bazel-bin/use-assembly/use_home/lib/use-gui.jar
