# Owner checks

Things only you can do or verify.

1. GitHub settings (Settings > Branches, rule for `main`):
   - require a pull request, require the status checks `gate` and `protected-paths`, require code-owner review, require linear history, block force pushes, do not allow bypassing, include administrators.
   - create the label `owner-approved`. Only you add it. A PR that changes a protected path (`docs/RULES.md`, `docs/RULES-ENFORCED.md`, `tools/`, `.github/`, `.githooks/`, `.claude/`, `analysis/`, `CODEOWNERS`) fails CI without it. The Stage 0b PR itself needs it.
2. Local clone: `git config core.hooksPath .githooks`.
3. CODEOWNERS uses `@duneshell` (the repo owner). Change it if the review account is another one.
4. Rules: add R5-R8 (see `docs/RULES-ENFORCED.md`) to `docs/RULES.md` in your own commit, or tell me to drop them.
5. Every PR that touches rendering: run `/nyxelshot` parity yourself until the harness exists (R1 is reviewer-only until Stage 4b).
