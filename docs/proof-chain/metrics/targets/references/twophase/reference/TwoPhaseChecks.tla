---- MODULE TwoPhaseChecks ----
\* The two claims that the comments of TwoPhase.tla and TCommit.tla make and
\* that the published configuration does not check.
EXTENDS TwoPhase
Consistent == TC!TCConsistent
FollowsCommitRule == TC!TCSpec
====
