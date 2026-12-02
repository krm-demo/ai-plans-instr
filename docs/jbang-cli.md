# JBang command line (parked)

**Status:** parked. Nothing of it is on `main`. The code lives only on the branch
[`ci-badges-jbang`](https://github.com/krm-demo/ai-plans-instr/tree/ci-badges-jbang)
(commit `afa7036`, 15 Nov 2026). Keep that branch until this is picked up again.

JBang is unrelated to the CI badges that share the branch name; for those see
[test-badges.md](test-badges.md).

## What it is

| File (on the branch) | What |
|---|---|
| `src/scripts/jbang/PlansCli.java` | a single-file command line (picocli): load, save, look up and search `PlanInstructions` in Postgres, using `plans-core` |
| `jbang-catalog.json` | the alias `plans`, so anyone can run it with `jbang plans@krm-demo/ai-plans-instr` |

JBang downloads the script's dependencies itself (`//DEPS` lines), so the user needs neither
a clone of the repo nor a build.

## How JBang finds the alias

- `jbang plans@krm-demo/ai-plans-instr` reads `jbang-catalog.json` from the **default branch**
  (`main`) of `krm-demo/ai-plans-instr`. So it works only after the catalog is merged.
- `jbang plans@krm-demo` reads the catalog of a repository named exactly
  **`krm-demo/jbang-catalog`**. One such repo could list the tools of every workshop repo
  (`core-utils`, `kafka-inspect`, …). It does not exist yet.

## To revive it

1. Rename the imports from `com.example.plans.*` to `org.krmdemo.plansinstr.*` (renamed in #5).
2. Fix the dependency: the script asks for `io.github.krm-demo:plans-core:0.1.0-SNAPSHOT`
   from Maven Central, which never hosts SNAPSHOT versions. Until there is a real release,
   it only works after `mvn install` on the same machine (`//REPOS mavencentral,mavenlocal`).
3. Decide where the catalog lives: in this repo, or in a shared `krm-demo/jbang-catalog`.
4. Merge it to `main` as its own PR, separate from the CI and badges work.
