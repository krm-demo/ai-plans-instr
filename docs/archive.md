# Archived work

Work that was not merged into `main`, kept on `archive/*` branches so nothing is lost.
They are read-only: never merge one directly. To use something from it, port it onto a fresh
branch from `main`, as its own PR.

## `archive/ci-badges-jbang`

[Branch](https://github.com/krm-demo/ai-plans-instr/tree/archive/ci-badges-jbang), commit
`afa7036`, 15 Nov 2026. Three commits on top of the code of that day.

**Why not merged:** written before the package rename (#5), the `VersionedEntity` storage (#6) and
`plans-math`. A trial merge has 5 conflicts (`pom.xml`, `plans-core/pom.xml`, `README.md`,
`DEPLOY.md`, and the Flyway migrations, which it moves from `plans-lambda` to `plans-core`), and its
Java code still uses `com.example.plans`.

**What is in it, and where it is described:**

| Part | Files | Notes |
|---|---|---|
| CI with coverage and a report site | `.github/workflows/ci.yml`, `.github/scripts/ci-report.py` | build, tests, JaCoCo, badges and a report page on GitHub Pages (via GitHub Actions Pages, unlike `plans-math`'s `gh-pages` branch). See [test-pages.md](test-pages.md). Superseded by `build.yml` and `core-utils-badges` (#14). |
| AWS deploy on every push to `main` | `ci.yml`, `.github/workflows/release.yml`, `infra/github-oidc.yaml`, `infra/template.yaml` | moves `sam deploy` and the database migration from the release workflow to `ci.yml` (switched on by hand); the AWS role then trusts pushes to `main` instead of release tags, and the stack outputs `SearchFunctionName` for a check after deploying. The release only publishes to Maven Central and attaches the jars to the GitHub release. These files belong together: taking `release.yml` alone would stop deployments. |
| Release steps | `DEPLOY.md` (section B. Maven Central) | the one-time `gpg` and `gh secret set` commands for publishing |
| Build | `pom.xml`, `plans-core/pom.xml` | sources and javadoc jars in every build, Postgres binaries pinned (`postgres.binaries.version`) |
| Migrations in `plans-core` | `plans-core/src/main/resources/plans/db/migration/` | `main` keeps them in `plans-lambda` (`V1`, `V2`); decide before porting |
| JBang command line | `src/scripts/jbang/PlansCli.java`, `jbang-catalog.json` | see [jbang-cli.md](jbang-cli.md) |
| License | `LICENSE` | MIT; `main` has no license file yet |

Its test for `PlanJdbcClient` is not needed: `main` has a newer one, and the cases it lacked were
ported in #13.
