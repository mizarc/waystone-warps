# S8a CI workflows and build edits (no unit tests; everything unverified, nothing was run here)

## Files
- changed: `build.gradle.kts` (jacoco, coverage rule, `ww.repeat`, bukkit test classpath, PIT behind `-PwithPit`; nothing else), `.github/workflows/unit-test.yml` (DB matrix + coverage), `.github/workflows/build.yml` (+ jar sanity step)
- new: `.github/workflows/{smoke,upgrade,nightly,codeql,release}.yml`, `.github/dependabot.yml`
- new: `ci/{jar_sanity,smoke,fetch_plugins,upgrade}.sh`; `docs/testplan/S8a.md`

## Extractions
- none

## Unverified
- `info.solidsoft.pitest` 1.19.0-rc.1 + `junit5PluginVersion` 1.2.1 exist and run on Java 25 (nightly job is `continue-on-error`)
- `extensions.configure<info.solidsoft.gradle.pitest.PitestPluginExtension>` property names (`targetClasses`, `threads`, `outputFormats`, `timestampedReports`) are Property types
- `configurations.testImplementation { extendsFrom(configurations.compileOnly.get()) }` works with paperweight userdev (remove it if the test build breaks)
- `jacocoTestCoverageVerification`: `classDirectories.setFrom(files(classDirectories.files.map { fileTree(it) { include(...) } }))` compiles
- JaCoCo 0.8.14 reads Java 25 (major 69) classes
- `jacocoTestReport` is `finalizedBy` of `test`, so every `./gradlew test` also writes the report
- MariaDB services: `healthcheck.sh --connect --innodb_initialized` and `MARIADB_*` env vars; `WW_TEST_MYSQL_DRIVER` = MYSQL / MARIADB
- Paper fill API v3 JSON shape (`channel`, `downloads."server:default".url`) and that Folia has builds for `MC_VERSION` (exit 78 = warning)
- `MC_VERSION: '26.2'` in `smoke.yml`/`upgrade.yml` matches what `paperDevBundle("26.2.build.+")` targets
- Console commands through a FIFO with `-Dterminal.jline=false`; the console data folder is `plugins/Waystones` (rootProject name)
- `ww waystones list CISmoke` for an unknown player only prints a message
- `ci/jar_sanity.sh` assumes `build/libs/Waystones-<version>.jar` is the shadow jar (no other jar in `build/libs` sorts first); class check reads `WaystoneWarps.class` major 69; size limit 15 MB (`MAX_JAR_MB`)
- Modrinth/Hangar slugs in `fetch_plugins.sh` (vault, plan, worldguard, worldedit, dynmap, squaremap, bluemap, pl3xmap, towny, PlaceholderAPI); a miss is a warning
- MySQL smoke: sed edits of `config.yml` keys (`type`, `mysql.host/database/username/password`); plugin start with the service DB `waystones_test`
- `release.yml`: newest `## [x.y.z]` found with `grep -oP`; `gh release create --draft` with the jar

## FOUND-BUG
- none

## NEEDS-BUILD
- none (S8a is the only owner of `build.gradle.kts`)

## LESSONS
- Exit code 78 from `ci/smoke.sh` / `ci/upgrade.sh` means "nothing to test against" (no server build / no release): workflows turn it into a warning
- Strict log check in plain/restart/mysql modes; with other plugins installed only problems near the word Waystone/mizarc fail

## Live-test
- First Actions run of every new workflow: paste the logs back (smoke ones upload `run/*/*.log`)
- Optional-plugin matrix: confirm which jars were really downloaded (look for `::warning::could not fetch`)

## Owner's three manual steps (no secrets needed; `GITHUB_TOKEN` is automatic)
1. Push, let `unit-test.yml` finish once, read the coverage line in the job summary (or the `coverage-*` artifact): that is the baseline.
2. Decide a minimum a little below the baseline, then run `./gradlew jacocoTestCoverageVerification -PcovMin=NN` (percent of lines, domain + application).
3. To enforce it in CI add `-PcovMin=NN` to the Gradle command in `unit-test.yml`; start `nightly.yml` once by hand (Actions > Nightly > Run workflow) and `upgrade.yml` after the first release exists.
