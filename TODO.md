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
  4 Dec 2026, not built yet. The spec, with the source of every value: [plans-core/docs/model-spec.md](plans-core/docs/model-spec.md) §6.
  - **All executions, no paging**: every plan execution is a row of every plans-table view. Drop the
    `keep-executed` cap (60) of `ExecutionBoard`, and the Time-Line's one lane per plan.
  - **No titles** anywhere (`PlanRef.title` goes).
  - **Columns**: the short plan id (`$.planInstr.planId`), the **audit status** (always, in every view), the middle,
    the timing.
  - **The middle** is the only difference: Main, the amounts as numbers and the thresholds as plans-math writes them
    (−τ_min [T_min ; T_max] +τ_max); Amount-Scale, the same as bars; Time-Line, only the time bars.
  - **The timing**: scheduled, retries, throttle wait, retry wait, exchange duration, duration, calculated from
    `$.auditEvents[*]`.
- **Timing in the `AuditEvent`s** (model-spec §4): done in the model: every event has `timeline`
  (`processingBegin`, `processingEnd`, `attempts[*]` with `attemptBegin`, `exchangeBegin`, `attemptEnd`), and
  `SweepSagaStage` measures one attempt per call; throttle delay, exchange duration and retry delay are calculated
  (`Attempt.throttleDelay()`, `exchangeDuration()`, `Timeline.retryDelays()`). The events are a sealed hierarchy in
  `plans-core`, one record per retriever (CheckOne, Balance, Positions, CheckLow, CheckHigh, SweptAmount), with
  Lombok's `@With` for `withTimeline`. Next, as the last step: the reactive pipelines (one for the cash-sweep
  stage, one per retriever for the HTTP timeout, the retries and the throttle, without resilience4j) recording
  every attempt; only completed events go to the Reactor sink and on to the `SseEmitter`. Then `ExecutionView`
  calculating the dashboard's timing from the events instead of the mock inventing it. Out of scope: the money
  move (TradeSweptIn + TransferSweptIn, TransferSweptOut + TradeSweptOut) after `SWEPT_IN` / `SWEPT_OUT`. Open:
  whether the balance split follows plans-math's zones (model-spec §7).
- Feed it from the test bank's December calendar instead of random amounts.
- Real executions: the timing of the `AuditEvent`s (above);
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
