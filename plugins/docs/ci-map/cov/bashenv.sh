if [ -n "${COV_TRACE:-}" ]; then
	exec {__cov_fd}>>"$COV_TRACE"
	BASH_XTRACEFD=$__cov_fd
	PS4='+ ${BASH_SOURCE}:${LINENO} '
	set -x
fi
