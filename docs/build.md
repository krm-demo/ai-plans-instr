# ai-plans-instr: how to build it

[← README](../README.md)

## What you need

- **A JDK 21 or newer.** CI uses 21, and 25 works too. The modules are compiled with `--release 21`.
- **Maven** (3.9 works). There is no Maven wrapper in this repository.
- **No database and no Docker.** The tests of Postgres use an embedded Postgres (`io.zonky.test:embedded-postgres`),
  which Maven downloads like any other library.
- **No AWS.** The normal build skips the tests that need AWS (the manual tests, below).

## Everything

```bash
git clone https://github.com/krm-demo/ai-plans-instr.git && cd ai-plans-instr
mvn verify
```

`verify` builds all five modules (`plans-core`, `plans-exec`, `plans-lambda`, `plans-math`, `plans-dashboard`): it
compiles them and runs their tests, coverage (JaCoCo) and test reports. It takes about two minutes. The jars land in
`<module>/target/`, including `plans-lambda/target/plans-lambda-shaded.jar` (the Lambda) and
`plans-dashboard/target/plans-dashboard-*.jar` (the dashboard).

The workflow [`build`](../.github/workflows/build.yml) runs `mvn -B verify javadoc:javadoc` on every pull request and
every push to `main`.

## One module

```bash
mvn -pl plans-core verify                   # one module
mvn -pl plans-exec -am verify               # one module, and the modules it depends on (-am)
mvn -pl plans-core test -Dtest=VersionedEntityJdbcClientTest   # one test class
```

## The dashboard on your machine

```bash
mvn -pl plans-dashboard -am spring-boot:run          # or, after mvn verify:
java -jar plans-dashboard/target/plans-dashboard-*.jar
open http://localhost:8080/                           # redirects to the live page, /sse-live-page
```

It needs no database and no AWS: a scripted mock feeds it. More: [plans-dashboard/README.md](../plans-dashboard/README.md).

## plans-math: pictures and the demo page

```bash
mvn -pl plans-math -am verify                      # build, both kinds of tests, coverage, JavaDoc, pictures, demo page
mvn -pl plans-math -am verify -Dgroups=demo        # only the demo tests (or -DexcludedGroups=demo)
mvn -pl plans-math compile exec:java@docs          # only the pictures, into plans-math/docs
```

More: [plans-math/README.md](../plans-math/README.md).

## The reports, as on GitHub Pages

The workflow assembles https://krm-demo.github.io/ai-plans-instr/main/ with
[`.github/scripts/pages.sh`](../.github/scripts/pages.sh). The badge numbers come from `core-utils-badges` of
[krm-demo/core-utils](https://github.com/krm-demo/core-utils), compiled from its sources. With a clone of core-utils
next to this one (`../core-utils`), everything stays in the git-ignored `target/`:

```bash
mvn verify javadoc:javadoc
javac -d target/core-utils-badges $(find ../core-utils/core-utils-badges/src/main/java -name '*.java')
.github/scripts/pages.sh target/site target/core-utils-badges
open target/site/index.html
```

## Manual tests: the CRUD benchmark

The tests tagged `manual` run the same CRUD scenario on local databases (H2, embedded Postgres, DynamoDB Local), and
on AWS ones when the workflow [`manual-tests`](../.github/workflows/manual-tests.yml) runs them:

```bash
mvn -pl plans-lambda -am test -Dgroups=manual -Dtests.excluded=none
```

More: [plans-lambda/README.md](../plans-lambda/README.md) and the README's
[Manual tests](../README.md#manual-tests-the-crud-benchmark).

## Deploy

Building is local, but deploying is not: the Lambdas and the database go to AWS as described in
[DEPLOY.md](../DEPLOY.md), and the dashboard goes there through the workflow
[`dashboard-deploy`](../.github/workflows/dashboard-deploy.yml).
