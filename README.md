# plans

[![build](https://github.com/krm-demo/ai-plans-instr/actions/workflows/build.yml/badge.svg)](https://github.com/krm-demo/ai-plans-instr/actions/workflows/build.yml)
[![Live dashboard](https://img.shields.io/badge/live-plans--dashboard.krm--demo.org-2EA44F?logo=googlechrome&logoColor=white)](https://plans-dashboard.krm-demo.org/)
[![dashboard-deploy](https://github.com/krm-demo/ai-plans-instr/actions/workflows/dashboard-deploy.yml/badge.svg)](https://github.com/krm-demo/ai-plans-instr/actions/workflows/dashboard-deploy.yml)
[![Reports of main](https://img.shields.io/badge/reports-tests_%C2%B7_coverage_of_main-4D7A97?logo=github&logoColor=f8981d&labelColor=4D7A97)](https://krm-demo.github.io/ai-plans-instr/main/)
[![plans-math demo](https://img.shields.io/badge/demo-plans--math-4D7A97?logo=github&logoColor=f8981d&labelColor=4D7A97)](https://krm-demo.github.io/ai-plans-instr/plans-math/)
[![License](https://img.shields.io/badge/license-Apache_2.0-4D7A97)](LICENSE)

A Java library and AWS Lambda functions that save and read `PlanInstructions` in Postgres, and a live dashboard of
their executions: **[plans-dashboard.krm-demo.org](https://plans-dashboard.krm-demo.org/)** (Server-Sent Events,
redeployed on every push to `main` that touches it; see [plans-dashboard/README.md](plans-dashboard/README.md)).
Asleep after an hour without visitors: wake it up with `scripts/dashboard-wake-up.sh` or the workflow
`dashboard-wake-up` ([scripts/README.md](scripts/README.md), with how to install `gh`).

**The domain** (cash sweep, and how plans are scheduled and executed): [plans-core/docs/domain.md](plans-core/docs/domain.md);
the model property by property: [plans-core/docs/model-spec.md](plans-core/docs/model-spec.md).

## Reports of the latest build of `main`

Every pull request and every push to `main` runs [`build`](.github/workflows/build.yml): tests, coverage and JavaDoc
of every module. On `main` they are published on GitHub Pages: **[reports of main](https://krm-demo.github.io/ai-plans-instr/main/)**.
The badge numbers are made by [`core-utils-badges`](https://github.com/krm-demo/core-utils/tree/main/core-utils-badges)
of [krm-demo/core-utils](https://github.com/krm-demo/core-utils); see [docs/test-pages.md](docs/test-pages.md).

| Module | Latest build of `main` |
|---|---|
| [`plans-core`](plans-core) | [![JUnit tests](https://img.shields.io/endpoint?url=https://krm-demo.github.io/ai-plans-instr/main/plans-core/badges/tests.json)](https://krm-demo.github.io/ai-plans-instr/main/plans-core/tests/) [![JaCoCo coverage](https://img.shields.io/endpoint?url=https://krm-demo.github.io/ai-plans-instr/main/plans-core/badges/coverage.json)](https://krm-demo.github.io/ai-plans-instr/main/plans-core/coverage/) [JavaDoc](https://krm-demo.github.io/ai-plans-instr/main/plans-core/apidocs/) |
| [`plans-exec`](plans-exec) | [![JUnit tests](https://img.shields.io/endpoint?url=https://krm-demo.github.io/ai-plans-instr/main/plans-exec/badges/tests.json)](https://krm-demo.github.io/ai-plans-instr/main/plans-exec/tests/) [![JaCoCo coverage](https://img.shields.io/endpoint?url=https://krm-demo.github.io/ai-plans-instr/main/plans-exec/badges/coverage.json)](https://krm-demo.github.io/ai-plans-instr/main/plans-exec/coverage/) [JavaDoc](https://krm-demo.github.io/ai-plans-instr/main/plans-exec/apidocs/) |
| [`plans-lambda`](plans-lambda) | [![JUnit tests](https://img.shields.io/endpoint?url=https://krm-demo.github.io/ai-plans-instr/main/plans-lambda/badges/tests.json)](https://krm-demo.github.io/ai-plans-instr/main/plans-lambda/tests/) [![JaCoCo coverage](https://img.shields.io/endpoint?url=https://krm-demo.github.io/ai-plans-instr/main/plans-lambda/badges/coverage.json)](https://krm-demo.github.io/ai-plans-instr/main/plans-lambda/coverage/) [JavaDoc](https://krm-demo.github.io/ai-plans-instr/main/plans-lambda/apidocs/) |
| [`plans-math`](plans-math) | [![JUnit tests](https://img.shields.io/endpoint?url=https://krm-demo.github.io/ai-plans-instr/main/plans-math/badges/tests.json)](https://krm-demo.github.io/ai-plans-instr/main/plans-math/tests/) [![JaCoCo coverage](https://img.shields.io/endpoint?url=https://krm-demo.github.io/ai-plans-instr/main/plans-math/badges/coverage.json)](https://krm-demo.github.io/ai-plans-instr/main/plans-math/coverage/) [JavaDoc](https://krm-demo.github.io/ai-plans-instr/main/plans-math/apidocs/) |
| [`plans-dashboard`](plans-dashboard) | [![JUnit tests](https://img.shields.io/endpoint?url=https://krm-demo.github.io/ai-plans-instr/main/plans-dashboard/badges/tests.json)](https://krm-demo.github.io/ai-plans-instr/main/plans-dashboard/tests/) [![JaCoCo coverage](https://img.shields.io/endpoint?url=https://krm-demo.github.io/ai-plans-instr/main/plans-dashboard/badges/coverage.json)](https://krm-demo.github.io/ai-plans-instr/main/plans-dashboard/coverage/) [JavaDoc](https://krm-demo.github.io/ai-plans-instr/main/plans-dashboard/apidocs/) · **[live page](https://plans-dashboard.krm-demo.org/)** |

## Folders

```
pom.xml                         parent: versions, Maven Central release profile
plans-core/                     the library (goes to Maven Central), org.krmdemo.plansinstr.core
  model/                        PlanInstructions, DdaAccInfo, InvAccInfo, ThresholdsInfo, RestInfo,
                                RuntimeInfo, PlanSearchCriteria, PlanApi, PlanExecution, PlanFrequency,
                                TimeSlot (records with Lombok builders; JSON by Jackson)
  model/enums/                  PlanType, PlanStatus, AuditStatus, MoneyMoveStage
  model/events/                 AuditEvent (sealed: one record per retriever), UnknownAuditEvent
  persistence/UuidV7Generator   time-ordered ids
  docs/                         domain.md (the domain), model-spec.md (the model), audit-status/ (the state machine)
  persistence/jdbc/             Postgres (Spring JdbcClient, no JPA):
    VersionedEntity             the envelope of every stored row: id, version, lastUpdatedAt,
                                lastUpdatedReason, payload
    VersionedEntityJdbcClient   insert, update with version check, find, delete for one table
    PlanJdbcClient              plans: load, save, lookup, search
plans-exec/                     plan execution, org.krmdemo.plansinstr.exec:
                                Postgres poller, reactive saga stages, retrievers
  *Retriever                    CheckOne, Balance, Positions, CheckLow, CheckHigh, Sweep
plans-lambda/                   the deployable Lambda (shaded jar), org.krmdemo.plansinstr.lambda
  function/PlanFunctions        Lambda functions: loadPlan, savePlan, lookupPlan, searchPlans
  RuntimeInfoConfig             host name, start time, build number
  MigrationFunctions            migrateDatabase (runs Flyway)
  resources/db/migration/       SQL schema
plans-math/                     a Java library: Balances Equilibrium, the swept amount per current balance
                                as an SVG without JavaScript (Thymeleaf), see plans-math/README.md
plans-dashboard/                the live SSE page of PlanExecutions (Spring Boot 4, WebFlux, Thymeleaf),
                                https://plans-dashboard.krm-demo.org/, see plans-dashboard/README.md
infra/template.yaml             AWS: network, Postgres, Lambdas, HTTP API
infra/github-oidc.yaml          AWS one-time: lets GitHub deploy without keys
infra/manual-tests.yaml         AWS: the databases of the manual tests (Aurora Serverless v2, DynamoDB, S3)
infra/manual-tests-role.yaml    AWS one-time: the role of the workflows manual-tests and aurora
infra/plans-dashboard-ec2.yaml  AWS: the dashboard's EC2 instance, Caddy (HTTPS), DNS, idle stop
infra/github-oidc-role.yaml     AWS one-time: the role krm-demo-github-infra of the dashboard workflows
.github/actions/aurora/         action: status, up, start, stop, down, open, close of those databases
.github/workflows/build.yml     every PR and push to main: build, tests, reports; on main also GitHub Pages
.github/scripts/pages.sh       assembles the GitHub Pages site from the build results
.github/workflows/release.yml   release workflow
.github/workflows/manual-tests.yml  by hand: the CRUD benchmark, see plans-lambda/README.md
.github/workflows/aurora.yml    by hand: create, start, stop, delete the databases of the benchmark
.github/workflows/dashboard-deploy.yml  every push touching the dashboard: stack, jar, restart, wait for the page
.github/workflows/aws-check.yml by hand: what the role krm-demo-github-infra sees in AWS
.github/workflows/dashboard-wake-up.yml   by hand: the dashboard is up, or its instance is started
.github/workflows/dashboard-go-sleep.yml  by hand: the dashboard's instance is stopped
scripts/                        dashboard-wake-up.sh, dashboard-go-sleep.sh (through gh); scripts/README.md
DEPLOY.md                       step by step guide
LICENSE                         Apache License 2.0
TODO.md                         what is open: decisions and next steps
docs/test-pages.md             test pages (GitHub Pages) and badges for any repo with JUnit or Jest
docs/jbang-cli.md               the JBang command line (parked)
docs/archive.md                 work kept on archive/* branches, not merged, and why
drain-to.sh, drain-to-java      copy this repo into another folder, see drain-to.md
```

## Manual tests: the CRUD benchmark

The tests tagged `manual` (`CrudBenchmarkTest` in plans-lambda) run the same CRUD scenario on
local databases (H2, embedded Postgres, DynamoDB Local) and on AWS ones (Aurora Serverless v2
PostgreSQL, DynamoDB, S3 by id). The normal build skips them; the workflow **manual-tests** runs them by
hand and shows the report on the summary page of the run. Details: [plans-lambda/README.md](plans-lambda/README.md).

### One-time setup: the repository variable `MANUAL_TESTS_ROLE_ARN`

The workflows `manual-tests` and `aurora` sign in to AWS through OIDC (no stored keys) as the
role of `infra/manual-tests-role.yaml`. Its ARN is kept **once**, in a repository variable, and
both workflows read it from there, instead of the ARN (and the account id in it) being written
into each workflow file:

1. deploy `infra/manual-tests-role.yaml` (CloudFormation, `CAPABILITY_NAMED_IAM`; parameter
   `CreateOidcProvider=false` when the account already has the GitHub OIDC provider);
2. copy its output `RoleArn`, for example `arn:aws:iam::123456789012:role/plans-manual-tests`;
3. GitHub: *Settings → Secrets and variables → Actions → Variables → New repository variable*,
   name `MANUAL_TESTS_ROLE_ARN`, value the ARN. A *variable*, not a secret: an ARN is not secret,
   and a variable can be read in the logs.

Without the variable the workflow runs only the local databases. Optional: `MANUAL_TESTS_REGION`
(default `us-east-1`).

## Tools

- [drain-to](drain-to.md): copies the files tracked by git into another folder, for
  example a copy of this repo on a work laptop. `.git` is skipped on both sides.
  There are two versions: `drain-to.sh` (bash + git) and `drain-to-java` (JDK 17+).

## Table `plan_instructions`

| column | type | meaning |
|---|---|---|
| plan_id | UUID, primary key | UUIDv7, sorts by creation time |
| payload | JSONB | the whole PlanInstructions |
| created_at, updated_at | TIMESTAMP(3) | UTC |
| version | BIGINT | optimistic locking |

## Example payload

```json
{
  "planId": "019a8c3e-6f2a-7b1c-9d4e-2a7f3c1b8e55",
  "planType": "RECURRING_INVESTMENT",
  "planStatus": "ACTIVE",
  "userId": "u1",
  "ddaAccInfo": { "ddaAccNum": "123", "ddaBankId": "B1" },
  "invAccInfo": { "invAccNum": "456", "occdCode": "X" },
  "currency": "USD",
  "thresholdInfo": { "thresholdMin": 10, "thresholdMax": 500, "nominalMin": 5, "nominalMax": 100 },
  "planFrequency": { "kind": "WEEKLY", "dayOfWeek": "MONDAY", "timeSlot": 5 },
  "restInfo": {
    "userAgent": "my-first-test/1.0",
    "timestamp": "2026-11-14T14:30:12.481Z",
    "runtimeInfo": {
      "fullHostName": "169.254.76.1",
      "startedAt": "2026-11-14T14:29:58.902Z",
      "buildNumber": "42-1a2b3c4"
    }
  },
  "createdAt": "2026-11-14T14:30:12.481",
  "updatedAt": "2026-11-14T14:30:12.481",
  "version": 0
}
```

`restInfo` is set by the server on every save. The values above are only an example.

## Build

A JDK 21 or newer and Maven. No database, no Docker, no AWS: the Postgres of the tests is an embedded one.

```bash
git clone https://github.com/krm-demo/ai-plans-instr.git && cd ai-plans-instr
mvn verify                                        # all five modules: compile, tests, coverage (about two minutes)
mvn -pl plans-core verify                         # one module (-am: with the modules it depends on)
mvn -pl plans-dashboard -am spring-boot:run       # the dashboard on http://localhost:8080/
```

More (one test class, plans-math pictures, the reports as on GitHub Pages, the manual tests): [docs/build.md](docs/build.md).
