#!/usr/bin/perl
# banned.pl patterns.txt dir... -> "id<TAB>count<TAB>first files"
use strict; use File::Find;
my $pf = shift; my (@p, %n, %f);
open P, $pf or die "$pf: $!";
while (<P>) { chomp; next if /^#|^$/; my ($id, $re) = split /\t/, $_, 2; push @p, [$id, qr/$re/s]; }
find(sub {
  return unless -f && /\.(java|json)$/;
  local $/; open F, $_ or return; my $s = <F>;
  for my $p (@p) { my $c = () = $s =~ /$p->[1]/g; if ($c) { $n{$p->[0]} += $c; $f{$p->[0]}{$File::Find::name} = 1 } }
}, @ARGV);
for my $id (sort keys %n) { my @fs = sort keys %{$f{$id}}; splice @fs, 5 if @fs > 5; print "$id\t$n{$id}\t", join(",", @fs), "\n"; }
