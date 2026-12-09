---- MODULE SeqJudge ----
\* The hand-written judge of unit S1: what the Sequences module gives for the sequences of s1.use,
\* and a stable sort written here. Each ASSUME is an invariant of s1.use that USE's check reports
\* as true. Valid is USE's rule for subSequence: undefined unless 1 <= lower <= upper <= size.
\* The judge does not use the TLC module's SortSeq: its CHOOSE over permutations fails on ties,
\* and only TLC's Java override gives it a value, whose tie order depends on the input order.
EXTENDS Integers, Sequences

VARIABLE x
Init == x = 0
Next == x' = x
Spec == Init /\ [][Next]_x

Valid(s, lo, hi) == 1 <= lo /\ lo <= hi /\ hi <= Len(s)
Key(v) == v * v
Before(a, b, byKey) == IF byKey THEN Key(a) < Key(b) ELSE a < b
\* e inserted into the sorted s before the first element that e does not come after, so e stays
\* before the elements it ties with, which come after it in the input: the sort is stable.
RECURSIVE Insert(_, _, _)
Insert(e, s, byKey) == IF s = <<>> THEN <<e>>
                       ELSE IF Before(Head(s), e, byKey) THEN <<Head(s)>> \o Insert(e, Tail(s), byKey)
                       ELSE <<e>> \o s
RECURSIVE Sort(_, _)
Sort(s, byKey) == IF s = <<>> THEN <<>> ELSE Insert(Head(s), Sort(Tail(s), byKey), byKey)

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
ASSUME Sort(<<3, 1, 2>>, FALSE) = <<1, 2, 3>>
ASSUME Sort(<<2, 1, 2>>, FALSE) = <<1, 2, 2>>
\* Ties keep their order, as USE's sort does: 3 stays before -3.
ASSUME Sort(<<3, -1, 2, -3>>, TRUE) = <<-1, 2, 3, -3>>
ASSUME Sort(<<>>, FALSE) = <<>>
====
