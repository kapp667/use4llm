---- MODULE AssumeFalse ----
EXTENDS Integers
CONSTANT N
ASSUME Positive == (N > 0) = TRUE
ASSUME Small == (N < 10) = TRUE
VARIABLE x
Init == x = 0
Next == UNCHANGED x
====
