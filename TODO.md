# TODO

What is open in ai-plans-instr, as of 4 Dec 2026. Everything else is merged on `main` (PRs up to #17, no open PRs)
and green: https://krm-demo.github.io/ai-plans-instr/main/. Remove an item when it is done.

## 1. Where the database migrations live (decides 2 and 3)

The Flyway migrations of `plan_instructions` are in `plans-lambda` (`resources/db/migration`, V1–V2), so
`PlanJdbcClientTest` lives there too, although it tests `PlanJdbcClient` of `plans-core`. The coverage shows it:
`plans-lambda` 0.0% (its 10 tests don't touch its own 4 classes), and `plans-core` 40.1% without them.

To decide:
- **Move** the migrations and the test into `plans-core` (the archive branch did this:
  `plans-core/src/main/resources/plans/db/migration`, see [docs/archive.md](docs/archive.md)). `MigrationFunctions`
  (Flyway location `classpath:db/migration`) then finds them in the `plans-core` jar. Check the Flyway location in the Lambda and run one deploy.
- **Or keep** them, and add a JaCoCo `report-aggregate` so `plans-core` counts the tests of `plans-lambda`.

## 2. `plan_execution` as a Flyway migration

`plans-exec/src/main/resources/plans/exec/db/plan_execution.sql` is applied by the tests only. Make it the next
migration (V3) where 1 decides. Then the next deploy creates the table in AWS.

## 3. Versions and releases

The version is fixed at `0.1.0-SNAPSHOT`. core-utils uses `<java>.<line>.<build>` (like `21.30.4`): every internal
release to GitHub Packages, a public one to Maven Central on demand. To decide whether this repo needs releases at
all: it is an application (the Lambda jar is deployed by `release.yml`), and only `plans-core` would be a library
for others.

## 4. `core-utils-badges` from Maven Central

`build.yml` compiles `core-utils-badges` from its sources at `CORE_UTILS_REF`, because it is not on Maven Central yet
(see TODO 2 of krm-demo/core-utils). After its public release, use `io.github.krm-demo:core-utils-badges` instead.

## 5. plans-dashboard (PR #16)

Live at https://plans-dashboard.krm-demo.org/ (AWS account 560574854768, stack `plans-dashboard`,
`infra/plans-dashboard-ec2.yaml`; Caddy + Let's Encrypt in front). Every push to `plans-dashboard` or `main` that
touches it redeploys, infrastructure included (`.github/workflows/dashboard-deploy.yml`, role
`krm-demo-github-infra` from `infra/github-oidc-role.yaml`). The instance stops itself after an hour with no page
open; `scripts/dashboard-wake-up.sh` (or the workflow `dashboard-wake-up`, or the next push) wakes it up, and
`scripts/dashboard-go-sleep.sh` puts it to sleep ([scripts/README.md](scripts/README.md)). `admin.plans-dashboard.krm-demo.org` is a placeholder.

Next:
- Debug the layout live (the point of the hollow mock).
- **The layout of the plans-table views** (Main, Amount-Scale, Time-Line; the State-chart is a diagram), agreed on
  4 Dec 2026, not built yet (where each value comes from: [docs/model-spec.md](docs/model-spec.md)):
  - **No titles anywhere** on the dashboard, not even on hover: `ExecutionView.PlanRef.title` (plan type, user,
    DDA and INV account numbers) is for benchmarks and logs, not for the page. Drop it from rows and lanes.
  - **1st column: the plan id**, short like a git hash (`09c45592`), monospace; the full UUID is copied on click.
    Source: `$.planInstr.planId` of the `plan_execution` payload (`PlanRef.planId`).
  - **2nd column: the audit status** (`col:audit_status` = `$.auditStatus`).
  - **The middle is the only part that differs**:
    - Main, numbers in the order of Cash-Sweep-Math: the threshold band `T_min … T`
      (`$.planInstr.thresholdInfo.thresholdMin` … `thresholdMax`), the balance x (`derived_prop_one` + T), one
      limit column for A or L (`derived_prop_two`: only one is set, A on the low branch in orange, L on the high
      branch in green, as on the State-chart), the total swept (min(x − T, limit); not stored yet).
    - Amount-Scale: the same as bars and marks on one scale; add the swept amount as a filled segment from T
      toward x, cut at the limit.
    - Time-Line: no amounts, only the time bars (due, execution, throttle and retry waits).
  - **Last: the timing**: scheduled (`col:scheduled_at`), retries, throttle wait, retry wait, duration (and
    perhaps an "exchange duration"). Except scheduled, these are **properties of the `AuditEvent` hierarchy**:
    the elements of `$.auditEvents[*]` in the `plan_execution` payload, told apart by `__eventType__`. So the
    dashboard reads them from the events, and `ExecutionView` stops having timing fields of its own.
    Today the events of `plans-exec` (`BALANCE`, `PROP_ONE`, `PROP_TWO`, `SWEEP`) carry only `at`, `status`,
    `value` and `error`, and the mock invents the timing. To do: add the durations to the events (which event
    type carries which one), then build `ExecutionView` from them.
  - **To decide**: the Time-Line has one lane per plan (all its executions over time), the other two one row per
    execution; in a lane, the status and the timing would be those of the latest execution.
- Feed it from the test bank's December calendar instead of random amounts.
- Real executions: the `AuditEvent`s in `PlanExecution.auditEvents` need the timing the mock invents (see the
  timing above);
  `plans-exec` publishes `ExecutionView`s; with several replicas, fan out by Postgres `LISTEN/NOTIFY` (no sticky
  sessions needed: every connection starts with a snapshot).
- Many rows: an SVG variant of Main / Amount-Scale (focus + context).
- The scripts: two of them started at the same moment on one machine start one run (PR #17, a lock in `$TMPDIR`;
  all four checks of [scripts/README.md](scripts/README.md#checking-the-scripts) passed on 4 Dec 2026). From two
  machines they can still start two runs of the same workflow; the concurrency group makes the second one wait, and
  it finds the dashboard awake and ends. Good enough for now; if it starts to matter, start runs with an input
  (say, a request id) and look for a run by it.

## 6. Parked

- The JBang command line: [docs/jbang-cli.md](docs/jbang-cli.md).
- Ideas for `plans-exec`, not built:
  - a retry limit: count the claims of an execution, and after N move it to FAILED or COMPENSATING, so a broken one
    stops coming back;
  - a wake-up by Postgres `LISTEN/NOTIFY` instead of only the timed poll (only a hint: keep the poll as fallback);
  - outcome events for outside consumers, written in the same transaction as the final state change.
