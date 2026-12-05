# The domain: cash sweep, and how plans are scheduled and executed

What this repository is about, in one place: the money side (the cash sweep) and the time side (scheduling and
executing plan instructions). Written on 4 Dec 2026 from what the repository already says (sources at the end).
Where it guesses, it says *(assumed)*; the questions for the owner are in §8. Corrections are welcome: this page is
meant to be fixed, not trusted.

How the model holds all of this, property by property: [model-spec.md](model-spec.md).

## 1. The picture in one paragraph

A user has a **current account** (a DDA, demand deposit account) and an **investment account**. A **cash sweep**
keeps the DDA's balance in a comfortable range by moving money between the two: too little, money comes **In** from
the investment account; too much, the excess goes **Out** to it. The user's wish is a **plan** (`PlanInstructions`).
The plan runs again and again on its own schedule; each run is a **plan execution** (`PlanExecution`): it reads the
balance, decides the direction, checks that the move is possible, and moves the money (or fails, and the plan needs
a human). Every step leaves an **audit event**, and the events are the execution's history.

Everything here is a demo ("krm-demo"): ideas tried in the open, with no tie to any real system.

## 2. Glossary

| Term | Meaning | In the code |
| --- | --- | --- |
| DDA | demand deposit account: the user's current account, whose balance the sweep keeps in range | `DdaAccInfo` |
| investment account | where the excess goes, and where missing money comes back from | `InvAccInfo` |
| balance *x* | the DDA's balance when an execution reads it | `BalanceRetriever` → `BalanceAuditEvent`, `PlanExecution.balance` |
| *T*<sub>min</sub>, *T*<sub>max</sub> | the comfortable range of *x*; one **target** *T* when equal | `ThresholdsInfo.thresholdMin`, `thresholdMax` |
| *τ*<sub>min</sub>, *τ*<sub>max</sub> | the smallest sweep In / Out worth making ("not worth the stamp" below it); 0: any | `ThresholdsInfo.nominalMin`, `nominalMax` |
| *A* (available) | what the investment account has (its market value): more cannot come back | `sweptInMax`: `PositionsRetriever` → `PositionsAuditEvent` |
| *L* (limit) | what the investment account can still take: `TOTAL_MONEY_MOVE_MAX` − its market value | `sweptOutMax`: `PositionsRetriever` → `PositionsAuditEvent` |
| swept amount *y* | how much a sweep moves for a balance *x* | `Sweep.at(x)` in plans-math |
| plan (plan instructions) | the user's standing order: accounts, kind of plan, thresholds, currency | `PlanInstructions` |
| plan type | `RECURRING_INVESTMENT`, `ONE_TIME_INVESTMENT`, `REBALANCING` (placeholders: "replace with your real plan types") | `PlanType` |
| plan status | `ACTIVE`, `PAUSED`, `CANCELLED` (terminal; the soft delete) | `PlanStatus` |
| plan execution | one run of a plan: the saga state, with a frozen copy of the plan | `PlanExecution` |
| retriever | one call the pipeline makes to an outside REST API; returns exactly one event type | `Retriever<E>` |
| data retriever | fetches a value the saga needs: the balance, the positions | `BalanceRetriever`, `PositionsRetriever` |
| check retriever | fetches nothing: a business validation; when it fails, the saga grounds out | `CheckOneRetriever`, `CheckLowRetriever`, `CheckHighRetriever` |
| audit event | the result of one exchange with a retriever, applied to the execution and kept in it | `AuditEvent` |
| timeline, attempt | when the pipeline began and ended an exchange with a retriever, and each try of it (throttle delay, exchange, retry delay); in the base of every event | `AuditEvent.Timeline`, `AuditEvent.Attempt` |
| audit status | where the execution is in its state machine | `AuditStatus` |
| grounded | failed for good: never claimed again; the plan needs a human (⏚ on the diagrams) | `AuditStatus.FAILED_STATUSES` |
| saga, stage | the execution's steps; each stage runs retrievers and folds their events into the execution | `SweepSagaPipeline`, `SweepSagaStage` |
| poller, lease | claims due executions from Postgres (`FOR UPDATE SKIP LOCKED`); the lease hides a claimed row from other workers for a while | `SweepSagaPostgresPoller`, `col:visible_at` |

## 3. The money side: Cash-Sweep-Math (plans-math)

For a balance *x* and the six parameters, the swept amount is

```
y(x) = A            x < Tmin − A                 Swept In Partial (all of A comes back, still short)
       Tmin − x     Tmin − A ≤ x ≤ Tmin − τmin   Swept In Full (exactly what is missing)
       0            Tmin − τmin < x < Tmax + τmax  In Nominal Min / In Range / In Nominal Max (nothing to do)
       x − Tmax     Tmax + τmax ≤ x ≤ Tmax + L   Swept Out (the excess)
       —            x > Tmax + L                 Swept Out Overflow: terminal failure ⏚
```

and Swept In Zero (money is needed but *A* = 0) is the other terminal failure ⏚. So there are **eight zones**
(`Zone` in plans-math): Swept In Zero, Swept In Partial, Swept In Full, In Nominal Min, In Range, In Nominal Max,
Swept Out, Swept Out Overflow. The two terminal ones move no money and are "like a yellow card: on the next round
the plan is cancelled or paused".

The library computes the zone and *y*, and draws them as one adaptive SVG; the demo page lets you drag the
parameters: https://krm-demo.github.io/ai-plans-instr/plans-math/. The article: *My balances sing romances*
(krm-demo.org, `swept-amount-math`).

## 4. The plan (`PlanInstructions`)

- Created, changed, paused and cancelled through the **REST API** (AWS Lambda, `plans-lambda`), stored in
  `plan_instructions` (Postgres) with optimistic locking. `CANCELLED` is terminal: the soft delete.
- Holds: the two accounts, the plan type, the currency, the four threshold parameters (all optional), and who saved
  it last (`restInfo`).
- Does **not** hold *A* and *L*: they describe the investment account at the moment of a run, so the execution
  fetches them (`PositionsRetriever`).

## 5. The time side: scheduling

- **Each plan has its own time.** Plans run on a flexible schedule, each with its own execution time and its own
  retries; that is why a batch job (Spring Batch, one bounded set per run) was rejected in favour of a Postgres state
  machine (`docs/POC-Spring-Batch-bidirectional-architectural-mismatch.md`, 15 Nov 2026).
- **The queue is the table.** A scheduled execution is a row of `plan_execution` with `SCHEDULED` and
  `scheduled_at`. Workers poll due, unfinished rows with `FOR UPDATE SKIP LOCKED` and take a **lease**
  (`visible_at`), so several instances share the work and no execution runs twice; a worker that dies leaves its row
  to be claimed again when the lease ends.
- **The next run is scheduled by the current one**: when an execution ends (success or grounded failure), the next
  execution of the plan is inserted in the same transaction, with a copy of the plan as it is **then**
  (`planInstr`). A later edit of the plan never changes a run already scheduled or done.
- **Time slots** (`TimeSlot`, 5 Dec 2026). A day is split into twelve two-hour slots, in **UTC**: `#0` =
  [00:00, 02:00) … `#11` = [22:00, 24:00). Slots replace any "recommended business times" of the real system
  (8:00, 10:00, 17:00, 19:00): those are ignored here. The dashboard may later show times in the browser's zone.
- **How often** (`PlanFrequency`, a **required** property of the plan instructions, 5 Dec 2026): a simplification
  for the demo of the real frequencies (which also pick days of week and first and last days). Every kind except
  `EVERY_TIME_SLOT` names the slot of the day its runs are due in:

  | `kind` | Parameters | Runs |
  | --- | --- | --- |
  | `ONE_TIME` | `timeSlot` | once: **not rescheduled** after it completes |
  | `EVERY_TIME_SLOT` | | in every slot: every two hours |
  | `DAILY` | `timeSlot` | every day |
  | `WEEKLY` | `dayOfWeek`, `timeSlot` | every `dayOfWeek` |
  | `MONTHLY` | `dayOfMonth` (1..31), `timeSlot` | every `dayOfMonth` (past a month's end: its last day) |
  | `TWICE_A_MONTH` | `firstDay` < `secondDay`, `timeSlot` | on both days |

- **`scheduledAt`** is the only thing the frequency produces, and the execution does not care about anything else:
  the run is due in the **first matching slot that begins after** a given instant, at a **random offset** inside
  it (uniform now; log-normal is an option), to the millisecond. The offset spreads the executions of many plans
  over the two hours, so there is no spike at one moment that the throttle would only slow down.
  - the **first** execution of a plan: the first matching slot after now (`PlanFrequency.first`);
  - the **next** execution (`NextRunPolicy.byFrequency`): when an execution completes, the frequency **of the plan
    instructions as they are then** gives the first matching slot after both the completed execution's
    `scheduledAt` and the moment it completed (a late execution does not schedule its successor into the past).
    A plan without a frequency is not scheduled or rescheduled.
  - the slot of an execution (`2026-DEC-05 (Sat) #5`) and its offset in it (`[00:00, 120:00)`) are **calculated**
    from `scheduledAt`, for display; the execution stores only `scheduledAt`.
- **After a failure** the plan is rescheduled by its frequency like after a success. It is **never paused
  automatically** (the real system pauses a plan after the second failure with the same reason; that rule is
  deliberately not repeated here).
- **The first execution** of a new plan: who inserts it, and when, is not written anywhere yet *(assumed: the
  REST API on create, or a reconciler that finds active plans without a scheduled execution)*.
- **Paused and cancelled plans**: whether a scheduled execution of a paused or cancelled plan runs, is skipped, or
  is removed, is not written anywhere yet.

## 6. The time side: executing (the saga)

An execution runs through stages; each stage needs the one before. Every exchange of the pipeline with a retriever
ends in an `AuditEvent`, applied to the execution and kept in `auditEvents`:

| Stage | Retriever / event | Asks | Leads to |
| --- | --- | --- | --- |
| 1. check one | `CheckOneRetriever` / `CHECK_ONE` (check) | the initial verification | `CHECK_ONE_PASSED`, or grounded `CHECK_ONE_FAILED` / `CHECK_ONE_TIMEOUT` |
| 2. the balance | `BalanceRetriever` / `BALANCE` (data) | the DDA's balance *x*: is it below the threshold? | `LOW_BALANCE` (Swept-In branch) or `HIGH_BALANCE` (Swept-Out branch); a failed fetch grounds check one |
| 3. the positions | `PositionsRetriever` / `POSITIONS` (data) | the investment account's market value: *A* and *L* | no transition; a failed fetch grounds the branch's check |
| 4. the branch check | `CheckLowRetriever` / `CHECK_LOW` or `CheckHighRetriever` / `CHECK_HIGH` (check) | can the sweep be made? | `CHECK_LOW_PASSED` / `CHECK_HIGH_PASSED`, or the branch's grounded pair |
| 5. the swept amount | `SweptAmountRetriever` / `SWEPT_AMOUNT` (calls nothing) | `sweptAmt`: min(*T* − *x*, *A*) In, *x* − *T* Out | `SWEPT_IN` / `SWEPT_OUT`; Swept In Zero / Swept Out Overflow: the branch's grounded pair |

Then **the money move**, two stages that move `sweptAmt`, out of the scope of the cash sweep: `SWEPT_IN` forwards to `TradeSweptInStage` then `TransferSweptInStage`; `SWEPT_OUT` to `TransferSweptOutStage` then
`TradeSweptOutStage` (`MoneyMoveStage.after(status)`).

Rules:
- **The first failure sticks.** A failed or timed-out step grounds the execution; later stages are skipped; it is
  never claimed again.
- **Timeline**: every event has one (`AuditEvent.Timeline`): `processingBegin`, `processingEnd` and its
  **attempts** (`attemptBegin`, `exchangeBegin`, `attemptEnd`). Each call to a REST API goes through a rate
  limiter (the throttle delay, `exchangeBegin − attemptBegin`) and is retried after a back-off (the retry delay,
  `attemptBegin − prev(attemptEnd)`); the exchange itself is `attemptEnd − exchangeBegin`. Only the instants are
  stored. *(Planned: a reactive pipeline per retriever with the HTTP timeout, the maximum number of attempts and the
  throttle, without resilience4j; today a call has a timeout and one attempt.)* An attempt produces no event: only
  the completed `AuditEvent` goes to the Reactor sink, which the dashboard's `SseEmitter` pushes to the browser.
- **Checkpoints** after each stage: the version is checked (optimistic locking) and the lease extended.
- **Unknown events**: an event of a type this worker does not know is kept as it is, and the worker leaves the
  execution to a newer one.
- **Replay**: status and derived properties can always be recomputed from the events.

## 7. Where the two sides meet, and where they do not yet

`AuditStatus` is where the money side meets the time side: `LOW_BALANCE` / `SWEPT_IN` is the In side,
`HIGH_BALANCE` / `SWEPT_OUT` the Out side. They do not match fully yet:

| plans-math zone | `AuditStatus` today |
| --- | --- |
| Swept In Partial, Swept In Full | `SWEPT_IN` (one status for both) |
| In Nominal Min, In Range, In Nominal Max (nothing to do) | none: the split sends every balance to In or Out |
| Swept Out | `SWEPT_OUT` |
| Swept In Zero, Swept Out Overflow (terminal) | `CHECK_LOW_FAILED` / `CHECK_HIGH_FAILED`, from the swept amount *(assumed: no statuses of their own)* |

The split uses *T*<sub>max</sub> alone (`BalanceAuditEvent`: balance − *T*<sub>max</sub>); plans-math uses all four
thresholds.

## 8. Questions for the owner

1. **Nothing to do**: a balance in range (or in a nominal zone) needs no sweep. Which status ends such an
   execution? A new success status (say `IN_RANGE`), or does the split already exclude it?
2. **The split**: should it follow plans-math (In below *T*<sub>min</sub> − *τ*<sub>min</sub>, Out from
   *T*<sub>max</sub> + *τ*<sub>max</sub>) instead of *T*<sub>max</sub> alone?
3. ~~**A and L**~~: answered 5 Dec 2026: `PositionsRetriever` (*A* = market value, *L* = `TOTAL_MONEY_MOVE_MAX` −
   market value). Still open: is `TOTAL_MONEY_MOVE_MAX` one constant for all plans, or per plan / per account?
4. **Swept In Zero / Swept Out Overflow**: grounded failures of the branch check, or statuses of their own? And who
   pauses or cancels the plan after one ("yellow card")?
5. **Partial vs full**: does the model need to tell Swept In Partial from Swept In Full?
6. ~~**The swept amount**~~: answered 5 Dec 2026: calculated at the end of the cash sweep; the money move moves it.
7. ~~**The next run**~~: answered 5 Dec 2026: by the plan's `PlanFrequency` (required, with its time slot), after a
   failure too, never paused automatically (§5).
8. **The first run** of a new plan: who schedules it?
9. **Paused / cancelled plans**: what happens to their scheduled executions?
10. **The real services** behind check one, the branch checks and the sweep: what are they (core banking, the
    investment platform), and which ones are throttled?
11. **Plan types**: what really differs between recurring investment, one-time investment and rebalancing for the
    sweep (are they all cash sweeps)?
12. **Currency**: one per plan for both accounts; no conversion?
13. ~~**The sweep step**~~: answered 5 Dec 2026: the money move is two stages after the cash sweep (trade and
    transfer, in the branch's order), out of scope; the cash sweep ends with `sweptAmt` and `SWEPT_IN` / `SWEPT_OUT`.

## Sources

- [plans-math/README.md](../../plans-math/README.md) and the article *My balances sing romances*
  (krm-demo.org, `docs/swept-amount-math.*.md` of krm-demo-org-site): the money side.
- [plans-exec/README.md](../../plans-exec/README.md), its `docs/poller.md` and `docs/saga-stage.md`: the saga.
- [docs/POC-Spring-Batch-bidirectional-architectural-mismatch.md](../../docs/POC-Spring-Batch-bidirectional-architectural-mismatch.md): why a Postgres state machine.
- [audit-status/README.md](audit-status/README.md) and the javadoc of `AuditStatus`, `PlanExecution`,
  `PlanInstructions`, `AuditEvent`.
- The owner's answers in the session of 4 Dec 2026: calculated vs persistent properties, the attempts of an event,
  no titles on the dashboard.
