# S8b prep (done in a pre-merge session; read ONLY this file, not S1-S8a.md)
## State
- All 8 section zips merged (S6 = final 3-part zip): 0 path collisions, `ww_check.py ALL` OK. Tree = base + this zip.
- Done already (S8b steps 1-5): merge, every NEEDS-BUILD applied, CODEMAP regenerated, CHANGELOG `[Unreleased]` written, CLAUDE.md cleaned (plan block removed, LESSONS merged into Gotchas).
- Fixes applied to production (all unverified, never compiled): DatabaseWriter enqueue lock (S3), `escapeForMessageFormat` runs (S6-A, Java-verified 50000 cases), `WarpNames.toTyped` `&`+section (S6-B), `PaidCosts.decode` finite amount + `ExtraWarpCosts` money cap (S1). Their 5 `@Ignore`s were deleted; 0 `@Ignore` left.
## Left open (not fixed on purpose)
- S2: download size is checked after the body is on disk (low risk; idea in S2.md).
- S4 optional: extract teleport cost/charge order into a pure class.
## Needs the owner (nothing here can compile)
1. Push, read the first Gradle + Actions logs, paste errors back. Compile spots: `Unverified` in each `S<n>.md`.
2. `bukkitcp/` tests need Bukkit on the test classpath (S8a adds `extendsFrom(compileOnly)`); if it fails, delete `src/test/kotlin/.../bukkitcp/`.
3. S8a manual steps: see `S8a.md` heading "Owner's three manual steps".
4. Live-tests: `Live-test` heading of each `S<n>.md`.
