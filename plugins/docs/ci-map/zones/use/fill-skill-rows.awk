# Usage: awk -F'\t' -f fill-skill-rows.awk runs/verify-await.rw.tsv runs/verify-process.rw.tsv actions.tsv > actions.new
# Fills reads and writes of the verify-await and verify-process rows from rw_from_strace.py output.
BEGIN { OFS = "\t" }
FILENAME ~ /await/ { ar = $2; aw = $3; next }
FILENAME ~ /process/ { pr = $2; pw = $3; next }
$3 == "U11 verify-await" {
	$5 = "measured (strace): " ar; $6 = "measured (strace): " aw
	$8 = $8 "; local 14 s plain, 11 s under strace --seccomp-bpf, rc 0 (runs/finish-runs.txt)"
	$14 = $14 "; reads/writes: runs/verify-await.rw.tsv by rw_from_strace.py"
}
$3 == "U12 verify-process" {
	$5 = "measured (strace): " pr; $6 = "measured (strace): " pw
	$8 = $8 "; local 28 s plain, 34 s under strace --seccomp-bpf, rc 0 (runs/finish-runs.txt)"
	$14 = $14 "; reads/writes: runs/verify-process.rw.tsv by rw_from_strace.py"
}
{ sub(/ local n\/as under strace;/, ";"); print }
