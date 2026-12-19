!create b : Buf
!b.n := 0
!b.got := 0
!b.puts := 0
?Tuple{n = b.n, got = b.got, puts = b.puts}
!b.consume()
?Tuple{n = b.n, got = b.got, puts = b.puts}
!b.put()
?Tuple{n = b.n, got = b.got, puts = b.puts}
resume 1
?Tuple{n = b.n, got = b.got, puts = b.puts}
!b.put()
?Tuple{n = b.n, got = b.got, puts = b.puts}
!b.put()
?Tuple{n = b.n, got = b.got, puts = b.puts}
resume 1
?Tuple{n = b.n, got = b.got, puts = b.puts}
resume 1
resume
exit
