# Model spec: PlanInstructions, PlanExecution, AuditEvent, AuditStatus

What each part of the model holds, who writes it, and where the dashboard shows it (or not yet), as of
4 Dec 2026. The model is described as the code has it; proposals and open questions are marked as such.

Notation:
- `col:x` is a real column of the table (a key or versioning column, or a copy of a payload value for queries);
- `$.x` is a JSON path in the table's `payload` (JSONB, the whole record);
- **Dashboard** names a view of https://plans-dashboard.krm-demo.org/: *Main*, *Amount-Scale*, *Time-Line*
  (the plans-table views) and *State-chart* (the diagram view). The agreed layout of the plans-table views
  (not built yet) is in [TODO.md](../TODO.md), item 5. *Now* is what the page shows today, fed by the hollow
  mock; *planned* is that layout.

Example values come from one execution of the live mock: plan `09c45592-…` (`user-06`, `REBALANCING`), which
ended `SWEPT_OUT`.

## 1. Two tables, one shape

Both tables are a *versioned entity* (`plans-core`, `persistence.jdbc`): a few columns for keys, versions and
queries, and the whole record in `payload`. When a record is read back, the column values win.

| Table | Columns | Payload | Written by |
| --- | --- | --- | --- |
| `plan_instructions` (`plans-lambda`, Flyway V1–V2) | `id`, `version`, `last_updated_at`, `last_updated_reason` | `PlanInstructions` | the REST API (Lambda) |
| `plan_execution` (`plans-exec`, `plan_execution.sql`, not a migration yet) | `id`, `version`, `last_updated_at`, `last_updated_reason`, `scheduled_at`, `visible_at`, `finished`, `audit_status`, `derived_prop_one`, `derived_prop_two` | `PlanExecution` | the saga (`plans-exec`) |

There is no foreign key between them: an execution embeds a **copy** of the plan instructions (§3).

## 2. `PlanInstructions` (`plans-core`, `model/PlanInstructions.java`)

What a user asked for: which accounts, which kind of plan, which limits. Owned by the REST API; the saga
only reads it (from its copy in the execution).

| Property | Where | Set by | Meaning | Example | Dashboard |
| --- | --- | --- | --- | --- | --- |
| `planId` | `col:id`, `$.planId` | the repository on create (UUIDv7, its first 48 bits are the creation time) | the plan's key | `09c45592-bf1f-6d74-93f4-e1b0d99a0054` | now: only as the Time-Line lane key; **planned: the 1st column**, short (`09c45592`) |
| `planType` | `$.planType` | the client | `RECURRING_INVESTMENT`, `ONE_TIME_INVESTMENT`, `REBALANCING` | `REBALANCING` | now: in the title; planned: not shown |
| `planStatus` | `$.planStatus` (checked by a constraint) | the client | `ACTIVE`, `PAUSED`, `CANCELLED` (terminal, the soft delete) | `ACTIVE` | not shown |
| `userId` | `$.userId` (indexed with `planType`) | the client | the owner | `user-06` | now: in the title; planned: not shown |
| `ddaAccInfo.ddaAccNum` | `$.ddaAccInfo.ddaAccNum` (indexed) | the client | the funding account (DDA) | `…0006` | now: last 4 digits in the title; planned: not shown |
| `ddaAccInfo.ddaBankId` | `$.ddaAccInfo.ddaBankId` | the client | the bank of the DDA | | not shown |
| `invAccInfo.invAccNum` | `$.invAccInfo.invAccNum` (indexed) | the client | the investment account | `…0006` | now: last 4 digits in the title; planned: not shown |
| `invAccInfo.occdCode` | `$.invAccInfo.occdCode` | the client | OCCD code of the investment account | | not shown |
| `currency` | `$.currency` | the client | ISO 4217, of every amount | `USD` | formats every amount |
| `thresholdInfo.thresholdMin` | `$.thresholdInfo.thresholdMin` | the client | **threshold**: the lower edge of the band | `16000.00` | Amount-Scale: the band; planned: Main too |
| `thresholdInfo.thresholdMax` | `$.thresholdInfo.thresholdMax` | the client | **threshold** T: the balance split (low < T ≤ high) | `20000.00` | Amount-Scale: the band; planned: Main too |
| `thresholdInfo.nominalMin`, `nominalMax` | `$.thresholdInfo.nominal…` | the client | bounds of the nominal amount | | not shown |
| `restInfo` | `$.restInfo` (`userAgent`, `timestamp`, `runtimeInfo`) | the server, on every save | who saved it, when, on which build | | not shown |
| `createdAt` | the time inside `planId` (no column since V2) | the repository | | | not shown |
| `updatedAt` | `col:last_updated_at` | the repository, on every save | | | not shown |
| `version` | `col:version` | the repository: 0, then +1 per update | optimistic locking: `null` on create | | not shown |

The **title** the dashboard shows today (`ExecutionView.PlanRef.title`: `rebalancing · user-06 · DDA …0006 → INV …0006`)
is not a property: it is built from `planType`, `userId` and the two account numbers. It goes away (no titles on
the dashboard).

## 3. `PlanExecution` (`plans-core`, `model/PlanExecution.java`)

One run of a plan: the saga state, an immutable snapshot that every `AuditEvent` turns into the next snapshot
(`execution = event.applyTo(execution)`). Owned by the saga (`plans-exec`: the poller claims due rows, the
stages call the retrievers and apply their events).

| Property | Where | Set by | Meaning | Example | Dashboard |
| --- | --- | --- | --- | --- | --- |
| `executionId` | `col:id`, `$.executionId` | `PlanExecution.schedule` (UUIDv7) | the execution's key | `e300b86a-d42b-…` | the row key of Main and Amount-Scale; not shown |
| `planInstr` | `$.planInstr` | `schedule`: a copy of the plan instructions at that moment | §2, frozen for this run: a later edit of the plan does not change it | | everything of §2 is read from here |
| `scheduledAt` | `col:scheduled_at`, `$.scheduledAt` | `schedule` | when it is due | `2026-12-02T16:10:00Z` | Main: *Scheduled*; Time-Line: the due tick; planned: 1st of the timing columns |
| `auditStatus` | `col:audit_status`, `$.auditStatus` | **derived** by `apply`: `AuditStatus.merge` of the events (the first failure sticks) | §5 | `SWEPT_OUT` | Main and Amount-Scale: the status chip; State-chart: the counts; header: the phase counts; planned: **the 2nd column** |
| `derivedPropOne` | `col:derived_prop_one`, `$.derivedPropOne` | **derived** by `PROP_ONE`: balance − T; `null` without a threshold | **threshold**-relative balance; the balance x = `derivedPropOne` + T | `5049.89` (x = `25049.89`) | Amount-Scale: the x mark; planned: Main, x |
| `derivedPropTwo` | `col:derived_prop_two`, `$.derivedPropTwo` | **derived** by `PROP_TWO`: the result of the branch check | the dashboard reads it as A (swept-in max, low branch) or L (swept-out max, high branch); **to confirm** | `10839.93` (L) | Amount-Scale: the A or L mark; planned: Main, one limit column |
| `auditEvents` | `$.auditEvents[*]` | `apply` appends each event | the full history, in order; `replay()` recomputes status and derived properties from it | 4 events | not shown directly; planned: the timing (§4) |
| `version` | `col:version` | the repository | optimistic locking: `null` before insert | | not shown |
| — | `col:visible_at` | the poller | the lease: claimable when `visible_at <= now` | | not shown |
| — | `col:finished` | the store | `auditStatus.isFinal()`, for the poller's index | | not shown |
| — | `col:last_updated_at`, `col:last_updated_reason` | the store | when, and why: the status written, or `CLAIMED` | | not shown |

Amounts are `numeric(18,2)`: the constructor rounds to 2 decimals (half-even), so record, JSON and column agree.

**Not in `PlanExecution`, but shown by the dashboard** (the mock invents them in `ExecutionView`):
`startedAt`, `finishedAt`, `retries`, `delays` (throttle and retry waits), and `totalSwept`. They are meant to come
from `auditEvents` (§4).

## 4. `AuditEvent` (`plans-core`, `model/events/AuditEvent.java`) and its types (`plans-exec`)

The result of one retriever. Each retriever produces exactly one event type, and each type comes from one
retriever. The interface is open: the types live next to their retrievers, outside `plans-core`. In JSON the type
is `__eventType__`; a type this build does not know is read as `UnknownAuditEvent` and written back unchanged
(and the execution is not run further: `hasUnknownEvents()`).

The interface: `at()` (when the retriever produced it), `status()` (the status it reports), `derive(input)` (the
derived properties it writes; called only when the status carries data).

| `__eventType__` | Record | Properties | Statuses | Derives | Retriever |
| --- | --- | --- | --- | --- | --- |
| `PROP_ONE` | `PropOneEvent` | `at`, `status`, `value`, `error` | `CHECK_ONE_PASSED`, `CHECK_ONE_FAILED`, `CHECK_ONE_TIMEOUT` | `derivedPropOne` = `value` − T (`value` is the balance) | check one: the initial verification, which reads the balance |
| `BALANCE` | `BalanceEvent` | `at`, `status`, `error` | `LOW_BALANCE`, `HIGH_BALANCE` (or the check-one failure when there is no threshold) | nothing | `BalanceRetriever`: splits on the sign of `derivedPropOne`, calls nothing |
| `PROP_TWO` | `PropTwoEvent` | `at`, `status`, `value`, `error` | `CHECK_LOW_*` or `CHECK_HIGH_*` (`PASSED`, `FAILED`, `TIMEOUT`) | `derivedPropTwo` = `value` | the branch check: low or high |
| `SWEEP` | `SweepEvent` | `at`, `status`, `error` | `SWEPT_IN`, `SWEPT_OUT`, or the branch's failure | nothing | the sweep that ends the saga |

Example `$.auditEvents` of a `SWEPT_OUT` run: the shape the code writes, with the amounts of the example and
made-up times (the mock does not produce events):

```json
[
  {"__eventType__": "PROP_ONE", "at": "2026-12-02T16:10:05Z", "status": "CHECK_ONE_PASSED", "value": 25049.89, "error": null},
  {"__eventType__": "BALANCE",  "at": "2026-12-02T16:10:05Z", "status": "HIGH_BALANCE", "error": null},
  {"__eventType__": "PROP_TWO", "at": "2026-12-02T16:10:40Z", "status": "CHECK_HIGH_PASSED", "value": 10839.93, "error": null},
  {"__eventType__": "SWEEP",    "at": "2026-12-02T16:10:56Z", "status": "SWEPT_OUT", "error": null}
]
```

### Durations, retries and waits: to add to the events

The dashboard's timing (retries, throttle wait, retry wait, the durations) are meant to be **properties of the
`AuditEvent` hierarchy**, read from `$.auditEvents[*]`. Today:

- no event carries a duration, a retry number or a wait: only `at`;
- the saga has no retries and no throttling: `SweepSagaStage` gives each retriever call a timeout
  (`retrieverTimeout`), and an exception, a timeout or an empty result becomes the event's failure, which is final
  ("grounded"; `TODO.md` item 6 parks a retry limit as an idea);
- `totalSwept` is in no event: `SWEEP` reports only the status.

Proposal, to decide:

| Property | On | Meaning | Gives the dashboard |
| --- | --- | --- | --- |
| `startedAt` (or `durationMs`) | every type | when the retriever call began; with `at`, the call's duration | the exchange duration of each step; the execution's start and duration |
| `attempt` | every type | 1 for the first try, then 2, 3… | *Retries* = max `attempt` − 1 |
| `waits` | every type | the throttle and retry waits before this call: `[{kind: THROTTLE\|RETRY, from, to}]` | the Time-Line's wait bars; the wait columns |
| `amount` | `SWEEP` | the amount moved | *Total swept* (now min(x − T, limit), computed by the mock) |

`startedAt` of the execution would be the first event's `startedAt` (or the claim, `col:last_updated_reason` =
`CLAIMED`), `finishedAt` the `at` of the event that made the status final. `ExecutionView` then gets these from the
events and stops inventing them.

## 5. `AuditStatus` (`plans-core`, `model/enums/AuditStatus.java`)

The state machine of an execution. Each event reports one; `PlanExecution.apply` keeps the incoming one, except
that the first failure sticks (`merge`). Stored by name (never rename a constant).

```
SCHEDULED ─► CHECK_ONE_PASSED ─┬─ balance < T ─► LOW_BALANCE  ─► CHECK_LOW_PASSED  ─► SWEPT_IN
    │                          └─ balance ≥ T ─► HIGH_BALANCE ─► CHECK_HIGH_PASSED ─► SWEPT_OUT
    ⏚ CHECK_ONE_FAILED / CHECK_ONE_TIMEOUT        ⏚ CHECK_LOW_* / CHECK_HIGH_* FAILED / TIMEOUT
```

| Group | Statuses | Means |
| --- | --- | --- |
| transient | `SCHEDULED`, `CHECK_ONE_PASSED`, `LOW_BALANCE`, `CHECK_LOW_PASSED`, `HIGH_BALANCE`, `CHECK_HIGH_PASSED` | the saga goes on; events with these carry data |
| success | `SWEPT_IN`, `SWEPT_OUT` | final; the next execution of the plan is scheduled |
| failed | `CHECK_ONE_*`, `CHECK_LOW_*`, `CHECK_HIGH_*` (`FAILED`, `TIMEOUT`) | final, "grounded": never claimed again |

The transitions are methods: `balance(balance − T)`, `checkPassed()`, `swept()`, `failure(timeout)`.

On the dashboard:
- **State-chart**: the diagram (rendered from `plans-core/src/main/statechart/`), with a live count per status;
- **status chip** on Main and Amount-Scale; planned: the 2nd column of every plans-table view;
- **header**: the counts per `ExecutionPhase` (a dashboard enum, derived, not stored): *to be executed*
  (not final, not started), *being executed* (not final, started), *executed* (final).

## 6. Open questions

1. `derivedPropTwo`: is it A (swept-in max) on the low branch and L (swept-out max) on the high branch, as the
   dashboard reads it? Then Cash-Sweep-Math's swept amount is min(x − T, L) out, and the like for in.
2. Durations, attempts, waits and the swept amount on the events (§4): which properties, on which types.
3. Retries and throttling: the saga has neither yet; are they a stage concern (`SweepSagaStage`) recorded on the
   events, or a retriever's own?
4. `nominalMin` / `nominalMax`: what they bound, and whether the dashboard shows them.
5. The Time-Line has one lane per plan; does a lane show the status and timing of the plan's latest execution?
