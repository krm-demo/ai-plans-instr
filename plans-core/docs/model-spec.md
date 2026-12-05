# Model spec: PlanInstructions, PlanExecution, AuditEvent, AuditStatus

The domain behind it (cash sweep, scheduling, executing): [domain.md](domain.md).

What each part of the model holds, who writes it, and where the dashboard shows it (or not yet), as of
4 Dec 2026. Each entity is split in two:

- **persistent properties**: the entity itself, stored in its table (a column, or a path in `payload`);
- **calculated properties**: not part of the entity. They are a way to display a persistent property (a sum, a
  difference, a format) or an auxiliary boolean, computed again whenever they are needed. Never store them as if
  they belonged to the entity, and never read the entity's meaning from them.

Notation:
- `col:x` is a real column of the table (a key or versioning column, or a copy of a payload value for queries);
- `$.x` is a JSON path in the table's `payload` (JSONB, the whole record);
- **Dashboard** names a view of https://plans-dashboard.krm-demo.org/: *Main*, *Amount-Scale*, *Time-Line*
  (the plans-table views) and *State-chart* (the diagram view). *Now* is what the page shows today, fed by the
  hollow mock; *planned* is the agreed layout (§6, and [TODO.md](../../TODO.md) item 5).

Example values come from one execution of the live mock: plan `09c45592-…` (`user-06`, `REBALANCING`), which
ended `SWEPT_OUT`.

## 1. Two tables, one shape

Both tables are a *versioned entity* (`plans-core`, `persistence.jdbc`): a few columns for keys, versions and
queries, and the whole record in `payload`. When a record is read back, the column values win.

| Table | Columns | Payload | Written by |
| --- | --- | --- | --- |
| `plan_instructions` (`plans-lambda`, Flyway V1–V2) | `id`, `version`, `last_updated_at`, `last_updated_reason` | `PlanInstructions` | the REST API (Lambda) |
| `plan_execution` (`plans-exec`, `plan_execution.sql`, not a migration yet) | `id`, `version`, `last_updated_at`, `last_updated_reason`, `scheduled_at`, `visible_at`, `finished`, `audit_status`, `balance`, `swept_in_max`, `swept_out_max` | `PlanExecution` | the saga (`plans-exec`) |

There is no foreign key between them: an execution embeds a **copy** of the plan instructions (§3).

## 2. `PlanInstructions` (`plans-core`, `model/PlanInstructions.java`)

What a user asked for: which accounts, which kind of plan, which thresholds. Owned by the REST API; the saga only
reads it, from its copy in the execution.

### Persistent properties

| Property | Where | Set by | Meaning | Example | Dashboard |
| --- | --- | --- | --- | --- | --- |
| `planId` | `col:id`, `$.planId` | the repository on create (UUIDv7: its first 48 bits are the creation time) | the plan's key | `09c45592-bf1f-6d74-93f4-e1b0d99a0054` | now: only as the Time-Line lane key; **planned: the 1st column**, short (`09c45592`) |
| `planType` | `$.planType` | the client | `RECURRING_INVESTMENT`, `ONE_TIME_INVESTMENT`, `REBALANCING` | `REBALANCING` | not shown (planned) |
| `planStatus` | `$.planStatus` (checked by a constraint) | the client | `ACTIVE`, `PAUSED`, `CANCELLED` (terminal, the soft delete) | `ACTIVE` | not shown |
| `userId` | `$.userId` (indexed with `planType`) | the client | the owner | `user-06` | not shown (planned) |
| `ddaAccInfo.ddaAccNum` | `$.ddaAccInfo.ddaAccNum` (indexed) | the client | the DDA (demand deposit account) whose balance is kept between the thresholds | `…0006` | not shown (planned) |
| `ddaAccInfo.ddaBankId` | `$.ddaAccInfo.ddaBankId` | the client | the bank of the DDA | | not shown |
| `invAccInfo.invAccNum` | `$.invAccInfo.invAccNum` (indexed) | the client | the investment account the sweeps go to and come from | `…0006` | not shown (planned) |
| `invAccInfo.occdCode` | `$.invAccInfo.occdCode` | the client | OCCD code of the investment account | | not shown |
| `currency` | `$.currency` | the client | ISO 4217, of every amount | `USD` | formats every amount |
| `thresholdInfo.thresholdMin` | `$.thresholdInfo.thresholdMin` | the client | **threshold** *T*<sub>min</sub> | `16000.00` | Amount-Scale: the band; planned: Main too |
| `thresholdInfo.thresholdMax` | `$.thresholdInfo.thresholdMax` | the client | **threshold** *T*<sub>max</sub> | `20000.00` | Amount-Scale: the band; planned: Main too |
| `thresholdInfo.nominalMin` | `$.thresholdInfo.nominalMin` | the client | **threshold** *τ*<sub>min</sub> | | not shown; planned: Main, with the band |
| `thresholdInfo.nominalMax` | `$.thresholdInfo.nominalMax` | the client | **threshold** *τ*<sub>max</sub> | | not shown; planned: Main, with the band |
| `planFrequency` | `$.planFrequency` (`{"kind":"WEEKLY","dayOfWeek":"MONDAY"}`) | the client (optional: missing = one-time) | how often the plan runs: `ONE_TIME`, `EVERY_TIME_SLOT`, `DAILY`, `WEEKLY` (`dayOfWeek`), `MONTHLY` (`dayOfMonth`), `TWICE_A_MONTH` (`firstDay`, `secondDay`); decides the time slot of the next execution ([domain.md](domain.md) §5) | `{"kind":"DAILY"}` | planned: a tooltip of the plan id |
| `restInfo` | `$.restInfo` (`userAgent`, `timestamp`, `runtimeInfo`) | the server, on every save | who saved it, when, on which build | | not shown |
| `updatedAt` | `col:last_updated_at` | the repository, on every save | | | not shown |
| `version` | `col:version` | the repository: 0, then +1 per update | optimistic locking (`null` on create) | | not shown |

The four **threshold** properties, and the two sweep parameters *A* and *L* that the plan does not hold, are
explained in [plans-math](../../plans-math/README.md#parameters) (Cash-Sweep-Math, "Balances Equilibrium"): which
zone a balance falls in, and how much is swept.

### Calculated properties

| Property | From | Use |
| --- | --- | --- |
| `createdAt` | the time inside `planId` (no column since V2) | display |
| `frequency()` | `planFrequency`, or `ONE_TIME` when missing | the next-run policy |
| `PlanRef.title` (dashboard) | `planType`, `userId`, the last 4 digits of both account numbers | the dashboard's first column today; **goes away** (no titles on the dashboard) |

## 3. `PlanExecution` (`plans-core`, `model/PlanExecution.java`)

One run of a plan: the saga state. Every exchange of the reactive pipeline with a retriever ends in an
`AuditEvent` (§4), which is applied to the execution (`execution = event.applyTo(execution)`) and becomes part of
it. Owned by the saga (`plans-exec`): the poller claims due rows, the stage (`SweepSagaStage`) calls the
retrievers and applies their events.

### Persistent properties

| Property | Where | Set by | Meaning | Example | Dashboard |
| --- | --- | --- | --- | --- | --- |
| `executionId` | `col:id`, `$.executionId` | `PlanExecution.schedule` (UUIDv7) | the execution's key | `e300b86a-d42b-…` | the row key; not shown |
| `planInstr` | `$.planInstr` | `schedule`: a copy of the plan instructions at that moment | §2, frozen for this run: a later edit of the plan does not change it | | §2 is read from here |
| `scheduledAt` | `col:scheduled_at`, `$.scheduledAt` | `schedule`: the slot's begin + a random offset | when it is due, to the millisecond, inside `timeSlot` | `2026-12-05T15:47:12.345Z` | Main: *Scheduled*; Time-Line: the due tick and where the bar begins |
| `timeSlot` | `$.timeSlot` (`date`, `index` 0..11, `zone`) | `schedule`: the slot the next-run policy chose | the two-hour slot the run was scheduled into ([domain.md](domain.md) §5); written `2026-DEC-05 (Sat) #5` | `{"date":"2026-12-05","index":5,"zone":"America/New_York"}` | planned: **the 2nd column of every plans-table view** (which run of the plan this row is) |
| `auditStatus` | `col:audit_status`, `$.auditStatus` | `apply`: `AuditStatus.merge` of the events (the first failure sticks) | §5 | `SWEPT_OUT` | now: Main and Amount-Scale; planned: **the 3rd column of every plans-table view** (after the plan id and the slot); State-chart: the counts |
| `balance` | `col:balance`, `$.balance` | `apply`, from `BALANCE` | *x*: the DDA's balance | `5549.89` | Amount-Scale: the balance mark |
| `sweptInMax` | `col:swept_in_max`, `$.sweptInMax` | `apply`, from `POSITIONS` | *A*: the investment account's market value; more cannot come back | `25000.00` | planned: Main, Amount-Scale |
| `sweptAmt` | `col:swept_amt`, `$.sweptAmt` | `apply`, from `SWEPT_AMOUNT` | what the money move moves | `230.25` | planned: Main, Amount-Scale |
| `sweptOutMax` | `col:swept_out_max`, `$.sweptOutMax` | `apply`, from `POSITIONS` | *L*: `TOTAL_MONEY_MOVE_MAX` − the market value; what the investment account can still take | `75000.00` | planned: Main, Amount-Scale |
| `auditEvents` | `$.auditEvents[*]` | `apply` appends each event | the full history, in order; the source of all timing (§4) | 4 events | planned: the timing columns and the Time-Line bars |
| `version` | `col:version` | the repository | optimistic locking (`null` before insert) | | not shown |
| `visibleAt` | `col:visible_at` | the poller | the lease: claimable when `visible_at <= now` | | not shown |
| `lastUpdatedAt`, `lastUpdatedReason` | `col:last_updated_at`, `col:last_updated_reason` | the store | when, and why: the status written, or `CLAIMED` | | not shown |

Amounts are `numeric(18,2)`: the constructor rounds to 2 decimals (half-even), so record, JSON and column agree.

### Calculated properties

| Property | From | Use |
| --- | --- | --- |
| `finished` (`col:finished`) | `auditStatus.isFinal()` | an auxiliary boolean, copied into a column only for the poller's index |
| `slotOffset()` | `scheduledAt − timeSlot.begin`, `[00:00, 120:00)` | planned: small print or a tooltip next to the slot |
| `planFrequency()` | `planInstr.frequency()` | display; the next run uses the plan instructions as they are **then** |
| `hasUnknownEvents()` | `$.auditEvents[*]` has an `UnknownAuditEvent` | auxiliary boolean: do not run the next stage |
| `replay()` | the events applied again to a fresh execution | a check of a stored row, equal to it unless changed some other way |
| `ExecutionPhase` (dashboard) | `auditStatus` and whether it started | the header's counts: to be executed, being executed, executed |
| the execution's start, end and duration | the first event's processing begin and the last event's processing end (§4) | display |
| retries, waits, exchange durations | the attempts of the events (§4) | display |
| the money-move stages | `MoneyMoveStage.after(auditStatus)`: `SWEPT_IN` → trade, transfer; `SWEPT_OUT` → transfer, trade | where the execution is forwarded |
| the dashboard's *Total swept* | the sum of `sweptAmt` | display |

## 4. `AuditEvent` (`plans-core`, `model/events/`)

The result of one exchange of the pipeline with a retriever. Each retriever produces exactly one event type, and
each type comes from one retriever. The hierarchy is **sealed**, and all of it lives in `plans-core`
(`model/events/`); the retrievers live in `plans-exec`:

```
sealed AuditEvent                      timeline(), status(), derive(…), withTimeline(…)
├── sealed DataAuditEvent              a data retriever fetches a value
│   ├── BalanceAuditEvent      BALANCE     ← BalanceRetriever
│   └── PositionsAuditEvent    POSITIONS   ← PositionsRetriever
├── sealed CheckAuditEvent             a check retriever fetches nothing, it validates
│   ├── CheckOneAuditEvent     CHECK_ONE   ← CheckOneRetriever
│   ├── CheckLowAuditEvent     CHECK_LOW   ← CheckLowRetriever
│   └── CheckHighAuditEvent    CHECK_HIGH  ← CheckHighRetriever
├── SweptAmountAuditEvent      SWEPT_AMOUNT ← SweptAmountRetriever (calculates, calls nothing)
└── UnknownAuditEvent          any other __eventType__, kept as it was read
```

In JSON the type is `__eventType__`. The subtypes are listed on `AuditEvent` itself (`@JsonSubTypes`), so a mapper
needs no registration. A type this build does not know is read as `UnknownAuditEvent` and written back unchanged.
Because the hierarchy is sealed, a `switch` over an event needs no `default` branch.

### Persistent properties: the timeline, in the base of every event

`AuditEvent` is the base of the hierarchy (an interface: Java records cannot extend a record). It requires
`timeline()`, so every event type has the record component `Timeline timeline`, and `withTimeline(…)`, with which
the pipeline stamps the times it measured (generated by Lombok: `@With` on the component). Both nested records,
`AuditEvent.Timeline` and `AuditEvent.Attempt`, are in `AuditEvent`:

| Property | JSON path in an event | Meaning |
| --- | --- | --- |
| `timeline.processingBegin` | `$.timeline.processingBegin` | the pipeline starts the exchange with the retriever |
| `timeline.processingEnd` | `$.timeline.processingEnd` | the event is ready (the last attempt ended, or the pipeline gave up) |
| `timeline.attempts[*].attemptBegin` | `$.timeline.attempts[*].attemptBegin` | the attempt starts; it may wait for the rate limiter (the throttle) first |
| `timeline.attempts[*].exchangeBegin` | `$.timeline.attempts[*].exchangeBegin` | the HTTP call to the retriever's service starts |
| `timeline.attempts[*].attemptEnd` | `$.timeline.attempts[*].attemptEnd` | the attempt ends: an answer, an error or the HTTP timeout |

Drawn horizontally, the time line of one exchange with a retriever is:

```
processingBegin
  [throttleDelay│exchangeDuration] retryDelay [throttleDelay│exchangeDuration] … [throttleDelay│exchangeDuration]
                                                                                              processingEnd
```

A timeline always has at least one attempt; the attempts are in time order, do not overlap, and lie inside
`[processingBegin, processingEnd]` (checked by the constructors). Only `UnknownAuditEvent` has no timeline (it keeps
the JSON it was read from).

`SweepSagaStage` measures it today: processing begins when the stage subscribes to the call, the exchange when the
retriever is invoked on the stage's scheduler, and everything ends when the event or the failure (an exception, a
timeout, no result) arrives. One attempt per call for now. Planned: a reactive pipeline per retriever, with the HTTP
timeout, the maximum number of attempts and the throttle, records the three instants of every attempt. An attempt
produces no event: only the completed `AuditEvent` goes to the Reactor sink, from which the `SseEmitter` pushes it
to the browser.

### Persistent properties: the event types

| `__eventType__` | Record | Components | Statuses | Writes into the execution | Retriever |
| --- | --- | --- | --- | --- | --- |
| `CHECK_ONE` | `CheckOneAuditEvent` | `timeline`, `status`, `error` | `CHECK_ONE_PASSED`, `CHECK_ONE_FAILED`, `CHECK_ONE_TIMEOUT` | nothing | `CheckOneRetriever` (check): the initial verification |
| `BALANCE` | `BalanceAuditEvent` | `timeline`, `status`, `balance`, `error` | `LOW_BALANCE`, `HIGH_BALANCE`; a failed fetch (or no threshold): `CHECK_ONE_FAILED` / `CHECK_ONE_TIMEOUT` | `balance` | `BalanceRetriever` (data): the DDA's current balance; splits on *T*<sub>max</sub> |
| `POSITIONS` | `PositionsAuditEvent` | `timeline`, `status`, `marketValue`, `moneyMoveMax`, `error` | the status it found (`LOW_BALANCE` / `HIGH_BALANCE`: no transition); a failed fetch: that branch's `*_FAILED` / `*_TIMEOUT` | `sweptInMax`, `sweptOutMax` | `PositionsRetriever` (data): the investment account's market value |
| `CHECK_LOW` | `CheckLowAuditEvent` | `timeline`, `status`, `error` | `CHECK_LOW_PASSED`, `CHECK_LOW_FAILED`, `CHECK_LOW_TIMEOUT` | nothing | `CheckLowRetriever` (check), only in `LOW_BALANCE` |
| `CHECK_HIGH` | `CheckHighAuditEvent` | `timeline`, `status`, `error` | `CHECK_HIGH_PASSED`, `CHECK_HIGH_FAILED`, `CHECK_HIGH_TIMEOUT` | nothing | `CheckHighRetriever` (check), only in `HIGH_BALANCE` |
| `SWEPT_AMOUNT` | `SweptAmountAuditEvent` | `timeline`, `status`, `sweptAmt`, `error` | `SWEPT_IN`, `SWEPT_OUT`; Swept In Zero / Swept Out Overflow: the branch's `*_FAILED` | `sweptAmt` | `SweptAmountRetriever`: calculates, calls nothing |

The saga, one stage each: check one → balance → positions → check low *or* check high (a retriever runs only where
it `appliesTo` the status) → the swept amount. A check retriever's `BusinessCheck` completes when it passes and signals an error
when it does not; the error becomes the check's `*_FAILED` (or `*_TIMEOUT`).

**The swept amount** ends the cash sweep. With *T* = *T*<sub>max</sub> (the threshold of the split) it is
Cash-Sweep-Math with one threshold and no nominals: `SWEPT_IN`: min(*T* − *x*, *A*) (Swept In Full or Partial);
`SWEPT_OUT`: *x* − *T*. *A* = 0 (Swept In Zero) or *x* − *T* > *L* (Swept Out Overflow) grounds the branch.

**The money move** (out of scope): the two stages after the cash sweep, which move `sweptAmt`. `SWEPT_IN` forwards to `TradeSweptInStage` then `TransferSweptInStage`; `SWEPT_OUT` to `TransferSweptOutStage` then
`TradeSweptOutStage` (`MoneyMoveStage.after(status)`).

Example, a `POSITIONS` with one retry (an element of `$.auditEvents[*]` of the `plan_execution` payload; made-up
times):

```json
{
  "__eventType__": "POSITIONS",
  "timeline": {
    "processingBegin": "2026-12-02T16:10:06.000Z",
    "processingEnd":   "2026-12-02T16:10:40.100Z",
    "attempts": [
      {"attemptBegin": "2026-12-02T16:10:06.000Z", "exchangeBegin": "2026-12-02T16:10:09.500Z", "attemptEnd": "2026-12-02T16:10:18.590Z"},
      {"attemptBegin": "2026-12-02T16:10:38.590Z", "exchangeBegin": "2026-12-02T16:10:38.700Z", "attemptEnd": "2026-12-02T16:10:40.100Z"}
    ]
  },
  "status": "HIGH_BALANCE", "marketValue": 25000.00, "moneyMoveMax": 100000.00, "error": null
}
```

### Calculated properties (display only)

| Displayed | From |
| --- | --- |
| `attempt.throttleDelay()` | `exchangeBegin − attemptBegin` (3.5 s in the first attempt above) |
| `attempt.exchangeDuration()` | `attemptEnd − exchangeBegin` (9.09 s above) |
| `timeline.retryDelay(i)`, `timeline.retryDelays()` | `attemptBegin − prev(attemptEnd)`: between two attempts, none after the last (20 s above) |
| `timeline.retries()` | `attempts.size() − 1` (1 above); of the execution: the sum over its events |
| `timeline.processingDuration()` | `processingEnd − processingBegin` |
| start, end and duration of the execution | the first event's `processingBegin`, the last event's `processingEnd` |
| `at()` | `timeline.processingEnd` |
| `PositionsAuditEvent.sweptInMax()`, `sweptOutMax()` | `marketValue`; `moneyMoveMax − marketValue` |
| `isFailed()`, `eventType()` | `status`, the `@JsonTypeName` |

None of these is written to JSON (`@JsonIgnore`).

`ExecutionView` (the dashboard's record) then computes these from `$.auditEvents[*]` and stops inventing them.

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

Calculated: `isTransient()`, `isSuccess()`, `isFailed()`, `isFinal()`, `carriesData()` (auxiliary booleans of the
groups) and the transitions `balance(…)`, `checkPassed()`, `swept()`, `failure(timeout)`.

On the dashboard: the State-chart (the diagram, with a live count per status) and **the status column of every
plans-table view** (planned: always the 2nd column).

## 6. The plans-table views (planned)

- **All executions, no paging.** Every plan execution is a row of every plans-table view, the Time-Line included.
  Today the board keeps only the newest 60 executed rows (`plans.dashboard.keep-executed`) and the Time-Line has
  one lane per plan: both change.
- **Columns:** the plan id (short), the **status** (always), then the middle, then the timing.
- **The middle** is the only part that differs: Main shows the amounts as numbers and the thresholds the way
  plans-math writes them (−*τ*<sub>min</sub> [*T*<sub>min</sub> ; *T*<sub>max</sub>] +*τ*<sub>max</sub>);
  Amount-Scale shows them as bars and marks; the Time-Line shows no amounts, only the time bars of §4.
- **The timing** (last): scheduled, retries, throttle wait, retry wait, exchange duration, duration, all calculated
  from `$.auditEvents[*]` (§4).
- **No titles** anywhere.

## 7. Open questions

1. ~~Where *A* and *L* come from~~: answered 5 Dec 2026: `PositionsRetriever` reads the investment account's market
   value; *A* = the market value, *L* = `TOTAL_MONEY_MOVE_MAX` − the market value (`PositionsAuditEvent`).
2. ~~The swept amount~~: answered 5 Dec 2026: calculated at the end of the cash sweep (`SweptAmountAuditEvent`),
   then moved by the money-move stages.
3. The balance split in `AuditStatus` uses *T*<sub>max</sub> alone (`BalanceAuditEvent`: balance − *T*<sub>max</sub>),
   while plans-math has the zones of *T*<sub>min</sub>, *T*<sub>max</sub>, *τ*<sub>min</sub> and *τ*<sub>max</sub>
   (In Range, the two In Nominal zones, Swept In Zero, Swept Out Overflow). Does the state machine follow
   plans-math later?
