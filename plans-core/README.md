# plans-core

The model of the plans and their executions, and its Postgres persistence (Spring `JdbcClient`, no JPA). Used by
`plans-lambda` (the REST API), `plans-exec` (the saga) and `plans-dashboard`.

**Start here:**

| Document | What |
| --- | --- |
| [docs/domain.md](docs/domain.md) | the domain: the cash sweep, how plans are scheduled and executed, a glossary, the open questions |
| [docs/model-spec.md](docs/model-spec.md) | the model property by property: persistent vs calculated, column or JSON path, who writes it, where the dashboard shows it |
| [docs/audit-status/](docs/audit-status/README.md) | the `AuditStatus` state machine and its diagrams |

**The model** (`org.krmdemo.plansinstr.core.model`):

| Class | What |
| --- | --- |
| `PlanInstructions` | a plan: the user's standing order (accounts, plan type, thresholds, currency) |
| `PlanExecution` | one run of a plan: the saga state, with a frozen copy of the plan and its audit events |
| `AuditEvent`, `UnknownAuditEvent` | the result of one exchange with a retriever (the types live in `plans-exec`) |
| `AuditStatus`, `PlanStatus`, `PlanType` | the enums |

The money side (Cash-Sweep-Math, the swept amount per balance) is in [plans-math](../plans-math/README.md).
