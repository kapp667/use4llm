#!/bin/bash
# mkclaims.sh: writes the U9a claim models and command files next to this script.
cd "$(dirname "$0")"
cat > race.use <<'EOF'
model Race

class Counter
attributes
  n : Integer
  last : Inc
end

class Inc
attributes
  c : Counter
operations
  process run()
  begin
    declare t : Integer;
    label Read: t := self.c.n;
    label Write: self.c.n := t + 1;
    self.c.last := self
  end
end
EOF
cat > setup.cmd <<'EOF'
!create c : Counter
!c.n := 0
!create p1, p2 : Inc
!p1.c := c
!p2.c := c
EOF
cat > race.cmd <<'EOF'
read setup.cmd
step
step p1
step p2
?c.n
step p1
step p2
?Tuple{n = c.n, last = c.last}
step
step p1
EOF
cat > serial.cmd <<'EOF'
read setup.cmd
step p1
step p1
step p2
step p2
?Tuple{n = c.n, last = c.last}
EOF
cat > errors.cmd <<'EOF'
read setup.cmd
!p1.run()
step c
step zz
step p1
!c.n := 5
undo
?c.n
EOF
cat > write.cmd <<'EOF'
read setup.cmd
step p1
step p2
!c.n := 7
step p2
step p1
write
write written.soil
EOF
cat > replay.cmd <<'EOF'
read written.soil
?Tuple{n = c.n, last = c.last}
step
EOF
cat > locked.use <<'EOF'
model Locked

class Counter
attributes
  n : Integer
  free : Boolean
end

class Inc
attributes
  c : Counter
operations
  process run()
  begin
    declare t : Integer;
    label Acq: await self.c.free;
    self.c.free := false;
    label Read: t := self.c.n;
    label Write: self.c.n := t + 1;
    label Rel: self.c.free := true
  end
end
EOF
cat > locked.cmd <<'EOF'
!create c : Counter
!c.n := 0
!c.free := true
!create p1, p2 : Inc
!p1.c := c
!p2.c := c
step p1
step p2
step p2
step p1
step p1
step
step p2
step p1
step p2
step p2
step p2
step p2
?c.n
step
EOF
cat > stuck.use <<'EOF'
model Stuck

class Lock
attributes
  free : Boolean
end

class Inc
attributes
  l : Lock
operations
  process run()
  begin
    label Acq: await self.l.free;
    self.l.free := false
  end
end
EOF
cat > stuck.cmd <<'EOF'
!create l : Lock
!l.free := true
!create p1, p2 : Inc
!p1.l := l
!p2.l := l
step p1
step p2
step p2
step
EOF
cat > loop.use <<'EOF'
model Loop

class Counter
attributes
  n : Integer
end

class Inc
attributes
  c : Counter
operations
  fair process run()
  begin
    declare k : Integer;
    label Start: k := 0;
    label Turn: while k < 2 do
      k := k + 1;
      self.c.n := self.c.n + 1
    end
  end
end

class Strong
operations
  fair+ process go()
  begin
    label A: goto A
  end
end

class Plain
operations
  process go()
  begin
    label A: goto A
  end
end
EOF
cat > loop.cmd <<'EOF'
!create c : Counter
!c.n := 0
!create p1, p2 : Inc
!p1.c := c
!p2.c := c
!create s : Strong
step p1
step p1
?c.n
step p2
step p2
step p1
?c.n
step p1
step p1
step p2
step p2
?c.n
step s
step s
step
info model
EOF
cat > bad.use <<'EOF'
model Bad

class A
operations
  process withParam(x : Integer)
  begin
    label L: x := 1
  end
end

class B
operations
  process withResult() : Integer
  begin
    label L: result := 1
  end
end

class C
operations
  process noLabel()
  begin
    declare x : Integer;
    x := 1
  end
end

class D
operations
  process loop()
  begin
    declare x : Integer;
    label L: x := 0;
    while x < 2 do x := x + 1 end
  end
end

class E
operations
  process branch()
  begin
    declare x : Integer;
    label L: if true then label M: x := 1 end;
    x := 2
  end
end

class F
operations
  process forLabel()
  begin
    declare x : Integer;
    label L: for i in Set{1, 2} do label M: x := i end
  end
end

class G
operations
  process one()
  begin
    label L: goto L
  end
  process two()
  begin
    label L: goto L
  end
end
EOF
cat > names.use <<'EOF'
model Names

class N
attributes
  process : Integer
  fair : Integer
operations
  process(x : Integer) : Integer = x + 1
  fair() : Integer = 2
  run()
  begin
    self.process := self.process(1);
    self.fair := self.fair()
  end
end
EOF
cat > names.cmd <<'EOF'
!create n : N
!n.run()
?Tuple{p = n.process, f = n.fair}
step
info model
EOF
cat > info.cmd <<'EOF'
info model
EOF
echo written
