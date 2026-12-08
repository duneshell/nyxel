#!/usr/bin/env bash
# Self-test: every check must be seen to reject a violating fixture. Exit 1 if any fixture is accepted.
set -u
ROOT=$(git rev-parse --show-toplevel); T=$(mktemp -d); trap 'rm -rf "$T"' EXIT
bad=0; ok() { echo "  ok   $1"; }; ko() { echo "FAIL selftest $1: gate did not reject"; bad=$((bad+1)); }
expect_fail() { local name=$1; shift; "$@" >"$T/out" 2>&1; if grep -q '^FAIL' "$T/out"; then ok "$name" >&2; else ko "$name"; fi; }
expect_pass() { local name=$1; shift; "$@" >"$T/out" 2>&1; local rc=$?; if [ $rc -eq 0 ] && ! grep -q '^FAIL' "$T/out"; then ok "$name" >&2; else echo "FAIL selftest $name: gate rejected a clean tree"; sed 's/^/    /' "$T/out"; bad=$((bad+1)); fi; }

# banned patterns: one fixture per id, empty baseline
mkdir -p "$T/an"
for f in "$ROOT"/tools/gate-tests/fixtures/*; do
  id=$(basename "$f"); id=${id%.*}; d="$T/src/$id"; mkdir -p "$d"; cp "$f" "$d/"
  expect_fail "banned $id" env GATE_SRC="$d" GATE_ANALYSIS="$T/an" "$ROOT/tools/gate.sh" banned
done
mkdir -p "$T/clean"; echo 'class A { void f() {} }' > "$T/clean/A.java"
expect_pass "banned clean file" env GATE_SRC="$T/clean" GATE_ANALYSIS="$T/an" "$ROOT/tools/gate.sh" banned

# repo-level checks run in a throw-away git repo with the real scripts
mk() { rm -rf "$T/r"; mkdir -p "$T/r"; cd "$T/r" || exit 1; git init -q -b main; git config user.email t@t; git config user.name t
  cp -r "$ROOT/tools" .; mkdir -p docs analysis ornithe/src/test ornithe/src/main
  printf '# r\n\n## Rule 1: x\n' > docs/RULES.md
  printf '| id | rule | check | where | RULES.md |\n|---|---|---|---|---|\n| R1 | x | banned | y | Rule 1 |\n' > docs/RULES-ENFORCED.md
  printf '| id |\n' > docs/COSTS.md
  printf 'tests 1\nsuppress 0\nunstatused 0\n' > analysis/ratchet.txt; : > analysis/banned-baseline.txt; : > analysis/cost-baseline.txt
  printf 'class T { @Test void a() { assertTrue(x); assertEquals(1, 1); } }\n' > ornithe/src/test/T.java
  git add -A; git commit -q -m base; git checkout -q -b feat; }
mk; G="$T/r/tools/gate.sh"
mk; expect_pass "ratchet unchanged" "$G" ratchet
mk; git rm -q ornithe/src/test/T.java; git commit -qm x; expect_fail "deleted test" "$G" ratchet
mk; echo 'class T { @Test void a() { assertTrue(x); } }' > ornithe/src/test/T.java; git commit -qam x; expect_fail "dropped assertion" "$G" ratchet
mk; echo 'class M { @SuppressWarnings("x") void f() {} }' > ornithe/src/main/M.java; git add -A; git commit -qm x; expect_fail "raised suppression" "$G" ratchet
mk; printf "tests 1\nsuppress 3\nunstatused 0\n" > analysis/ratchet.txt; git commit -qam x; expect_fail "raised ratchet baseline" "$G" ratchet
mk; echo 'R6-overwrite 1' > analysis/banned-baseline.txt; git add -A; git commit -qm x; echo 'R6-overwrite 2' > analysis/banned-baseline.txt; expect_fail "raised banned baseline" "$G" ratchet
mk; echo 'edit' >> docs/RULES.md; git commit -qam x; expect_fail "RULES.md edit without label" env -u OWNER_APPROVED CI=1 "$G" protected
mk; echo 'edit' >> docs/RULES.md; git commit -qam x; expect_pass "RULES.md edit with label" env CI=1 OWNER_APPROVED=1 "$G" protected
mk; echo 'x' > ornithe/src/main/M.java; git add -A; git commit -qm x; expect_pass "unprotected edit" env CI=1 "$G" protected
mk; printf '\n## Rule 2: y\n' >> docs/RULES.md; expect_fail "rule without row" "$G" coverage
mk; echo '| R2 | x | nonexistent | y | Rule 1 |' >> docs/RULES-ENFORCED.md; expect_fail "row with missing check" "$G" coverage
mk; expect_pass "coverage clean" "$G" coverage
mk; printf 'class W { void f() { glDrawArrays(); } }\n' > ornithe/src/main/W.java; expect_fail "unjustified cost site" "$G" costs
mk; printf 'class W { void f() { glDrawArrays(); } }\n' > ornithe/src/main/W.java; echo '| ornithe/src/main/W.java | draw | 1ms | 3ms | bench |' >> docs/COSTS.md; expect_pass "justified cost site" "$G" costs
# red-green: fix commit whose test passes on the parent / without test / correct
mk; echo ok > ornithe/src/main/Fix.txt; printf 'class FooTest {}\n' > ornithe/src/test/FooTest.java; git add -A; git commit -qm 'fix(a): b'
expect_fail "fix test passes on parent" env RG_TEST_CMD="true" "$T/r/tools/red-green.sh"
mk; echo ok > ornithe/src/main/Fix.txt; git add -A; git commit -qm 'fix(a): b'; expect_fail "fix without test" "$T/r/tools/red-green.sh"
mk; echo ok > ornithe/src/main/Fix.txt; printf 'class FooTest {}\n' > ornithe/src/test/FooTest.java; git add -A; git commit -qm 'fix(a): b'
printf '#!/bin/sh\ntest -f ornithe/src/main/Fix.txt\n' > "$T/cmd.sh"; chmod +x "$T/cmd.sh"
expect_pass "fix test fails then passes" env RG_TEST_CMD="$T/cmd.sh" "$T/r/tools/red-green.sh"
[ "$bad" -eq 0 ] || exit 1
