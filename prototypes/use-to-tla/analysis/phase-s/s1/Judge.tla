---- MODULE Judge ----
\* The hand-written judge of unit S1: what the Sequences and TLC modules give for the sequences
\* of s1.use. Each ASSUME is an invariant of s1.use that USE's check reports as true. Valid is
\* USE's rule for subSequence: undefined unless 1 <= lower <= upper <= size.
EXTENDS Integers, Sequences, TLC

VARIABLE x
Init == x = 0
Next == x' = x
Spec == Init /\ [][Next]_x

Valid(s, lo, hi) == 1 <= lo /\ lo <= hi /\ hi <= Len(s)
Key(v) == v * v
ByKey(a, b) == Key(a) < Key(b)

ASSUME Tail(<<1, 2, 3>>) = <<2, 3>>
ASSUME Len(<<7>>) < 2
ASSUME SubSeq(<<1, 2, 3>>, 2, 2) = <<2>>
ASSUME SubSeq(<<1, 2, 3>>, 1, 3) = <<1, 2, 3>>
ASSUME SubSeq(<<1, 2, 3>>, 1, 2) = <<1, 2>>
ASSUME SubSeq(<<1, 2, 3>>, 3, 3) = <<3>>
ASSUME ~Valid(<<1, 2, 3>>, 2, 4)
ASSUME ~Valid(<<1, 2, 3>>, 0, 2)
ASSUME ~Valid(<<1, 2, 3>>, 3, 2)
ASSUME <<1, 2>> \o <<3, 1>> = <<1, 2, 3, 1>>
ASSUME <<1, 2>> \o <<>> = <<1, 2>>
ASSUME SortSeq(<<3, 1, 2>>, LAMBDA a, b : a < b) = <<1, 2, 3>>
ASSUME SortSeq(<<2, 1, 2>>, LAMBDA a, b : a < b) = <<1, 2, 2>>
\* Ties keep their order, as USE's sort does: 3 stays before -3.
ASSUME SortSeq(<<3, -1, 2, -3>>, ByKey) = <<-1, 2, 3, -3>>
ASSUME SortSeq(<<>>, LAMBDA a, b : a < b) = <<>>
====
