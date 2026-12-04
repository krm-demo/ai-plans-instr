# plans-lambda

The deployable Lambda (shaded jar): `PlanFunctions` (load, save, lookup, search), Flyway
migrations, and the **CRUD benchmark** of the manual tests.

## The CRUD benchmark — «Что тебе снится, крейсер Аврора?»

`src/test/java/.../lambda/manual/CrudBenchmarkTest` runs one scenario on every database that it
can reach and writes a report that explains itself: `target/manual-tests/summary.md`.

| kind | target | what it is |
|---|---|---|
| local | `h2` | H2 in memory, in the JVM. Its own table (columns + JSON): H2 cannot run our Postgres schema (JSONB, `->>`) |
| local | `embedded-postgres` | a real PostgreSQL 17 started by [Zonky](https://github.com/zonkyio/embedded-postgres) in the test, our real code (`PlanJdbcClient`, Flyway) |
| local | `embedded-dynamodb` | AWS's DynamoDB Local in-process (`software.amazon.dynamodb:DynamoDBLocal`), in memory, no Docker |
| cloud | `aurora-postgres` | Aurora Serverless v2 PostgreSQL 17 (pauses itself at 0 ACU), our real code |
| cloud | `dynamodb` | a DynamoDB table on demand, the plan as a native map |
| cloud | `s3` | an S3 bucket, one JSON object per plan (`plans/<id>.json`); by id only, no search |

*Local* targets are for unit tests and local games: free, no network. *Cloud* targets are the
managed services that the Lambdas would use.

### The scenario

0. ping: `SELECT 1` (DynamoDB: a read of a missing key; S3: a HEAD of a missing key) a thousand times — the round trip alone;
1. create N plans (`-Dmanual.plans`, 10 000 by default), ten per user, of random types;
2. load each by id; update each with a version check;
3. per user (not on S3): lookup(user, type), plans of the user, active plans of the user, plans of the DDA account;
4. the newest plan of every user in one query, ten times: `DISTINCT ON` in Postgres, `ROW_NUMBER()` in H2 (it has no `DISTINCT ON`), none in DynamoDB;
5. delete each.

**S3** is a key-value store without indexes, so it takes part in the operations by id only.
Create is a PUT with `If-None-Match: *` (fails when the key exists), update a PUT with
`If-Match: <ETag>` (S3 refuses it when the object changed: the optimistic lock, one round trip
because the target remembers the ETag of the version it last read or wrote), delete one DELETE.
The version and the timestamps are the object's metadata (`x-amz-meta-*`), the body is the plan.

One operation at a time, one thread, one open connection: these are latencies, not throughput.
For every operation the report gives *count*, *total*, *ops/s*, and the percentiles:
*p50* (median: half were faster), *p95* (1 in 20 was slower), *p99* (1 in 100 was slower), *max*.

### Running it

- **GitHub**: Actions → **manual-tests** → *Run workflow* (by hand only). It creates the AWS
  databases when they are missing, starts a stopped cluster, opens Postgres for the runner's IP
  only, runs the tests and puts `summary.md` on the summary page of the run. Setup: the
  repository variable `MANUAL_TESTS_ROLE_ARN`, see the [README of the repository](../README.md).
- **Locally**, only the local targets:
  ```
  mvn -pl plans-lambda -am test -Dgroups=manual -Dtests.excluded=none
  ```
  The cloud targets take part when `PLANS_PG_URL`, `PLANS_PG_USER`, `PLANS_PG_PASSWORD` (Aurora)
  and `PLANS_DDB_TABLE` / `PLANS_S3_BUCKET` with AWS credentials (DynamoDB / S3) are set.
- **The databases** without the tests: Actions → **aurora**: `status`, `up`, `start`, `stop`,
  `down` (deletes everything with the data; type `down` into *confirm*).

### Cost

**Not free.** Every run of 10 000 plans costs about **$0.25–0.45** in AWS, and the stack costs
about **$4 a month** while it exists, run or not. The report of each run (`summary.md`, on the
summary page of the run) works out what that run cost from the operations it made
(`BenchCost`). Prices: us-east-1, on demand, 2026-12-04.

| what | per run of 10 000 plans | while the stack exists |
|---|--:|--:|
| Aurora Serverless v2: 0.5–2 ACU × (the run + 15 idle minutes until it pauses) at $0.12 per ACU-hour, I/O $0.20 per million | ~$0.05–0.25 | storage $0.10 per GB-month (cents) |
| Aurora's public IPv4 address, $0.005 an hour | — | ~$3.65 a month |
| the Aurora password in Secrets Manager | — | $0.40 a month |
| DynamoDB on demand: 30 000 writes × 3 write units (table + 2 indexes) at $0.625 per million; reads cost a fraction of a cent | ~$0.06 | nothing (the benchmark deletes its items) |
| S3: 20 000 PUTs at $0.005 per 1 000 (≈ $0.10), 11 000 GET/HEADs at $0.0004 per 1 000, DELETEs free | ~$0.10 | nothing (the bucket is emptied; leftovers expire after a day) |
| data out of AWS to the runner: some tens of MB | ~$0 (first 100 GB a month are free) | — |

The cost grows with the number of plans (`plans` input of the workflow): 1 000 plans cost a
tenth. The workflow **aurora** → `down` deletes the stack and with it the monthly part.

**When to run it.** The same code against the same AWS services gives about the same numbers
(only the runner's distance to AWS moves *ping*, and every cloud line with it). Run it again
when something changes: the code, the region, the capacity settings, an AWS release.
