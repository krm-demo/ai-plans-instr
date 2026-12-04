# Test pages and badges for any repo (JUnit or Jest)

How to give any GitHub repo with JUnit or Jest tests its own **GitHub Pages site of test results**
(tests, coverage, JavaDoc, and for `plans-math` a demo page with one picture per test case), with
README badges that show the numbers and link into that site. No third-party service.

The working examples: **https://krm-demo.github.io/ai-plans-instr/main/** (every module) and
**https://krm-demo.github.io/ai-plans-instr/plans-math/** (a demo page), built by `.github/workflows/build.yml`
on every push to `main`. The README badges are only the
doorway: their numbers are files on that same Pages site.

## The idea

1. **Build status:** GitHub draws it itself:
   `https://github.com/<owner>/<repo>/actions/workflows/<workflow>.yml/badge.svg?branch=main`.
2. **Tests and coverage:** CI reads the test and coverage reports and writes two tiny JSON files
   in the shields.io *endpoint* format:
   ```json
   {"schemaVersion": 1, "label": "JUnit tests", "message": "241 passed", "color": "brightgreen"}
   ```
3. CI publishes them on the repo's GitHub Pages, e.g. `https://<owner>.github.io/<repo>/<project>/badges/tests.json`.
4. The README shows them through shields.io:
   ```markdown
   [![tests](https://img.shields.io/endpoint?url=https://<owner>.github.io/<repo>/<project>/badges/tests.json)](https://<owner>.github.io/<repo>/<project>/)
   ```

The site itself is the main thing: test report pages, coverage report, JavaDoc, demo pages.
The badge numbers are two small files in it, and each badge links to the matching report.

## Where to get the numbers

| | Tests | Coverage |
|---|---|---|
| **JUnit (Maven/Gradle)** | Surefire/Gradle XML: `target/surefire-reports/TEST-*.xml` (attributes `tests`, `failures`, `errors`, `skipped`) | JaCoCo: `target/site/jacoco/jacoco.csv` (sum `LINE_COVERED` / (`LINE_COVERED` + `LINE_MISSED`)) or `jacoco.xml` |
| **Jest** | `jest --ci --json --outputFile=jest-results.json` (`numPassedTests`, `numFailedTests`); or the `jest-junit` reporter to get the same XML as JUnit | `jest --coverage --coverageReporters=json-summary` → `coverage/coverage-summary.json` (`total.lines.pct`) |

Jest, with `jq` in the workflow:

```bash
mkdir -p site/badges
jq '{schemaVersion: 1, label: "Jest tests",
     message: ("\(.numPassedTests) passed" + (if .numFailedTests > 0 then ", \(.numFailedTests) failed" else "" end)),
     color: (if .numFailedTests > 0 then "red" else "brightgreen" end)}' jest-results.json > site/badges/tests.json
jq '{schemaVersion: 1, label: "coverage", message: "\(.total.lines.pct)%",
     color: (if .total.lines.pct >= 80 then "brightgreen" elif .total.lines.pct >= 60 then "yellow" else "orange" end)}' \
   coverage/coverage-summary.json > site/badges/coverage.json
```

## What exists in this repo

- **Every module (live, on `main`).** The parent `pom.xml` gives every module JaCoCo, the Open Test Reporting XML
  of JUnit and `exec:java@open-test-html` (XML to HTML). [`.github/workflows/build.yml`](../.github/workflows/build.yml)
  runs `mvn verify javadoc:javadoc` on every pull request and every push to `main`, and
  [`.github/scripts/pages.sh`](../.github/scripts/pages.sh) assembles `main/<module>/` with `tests/`, `coverage/`,
  `apidocs/` and `badges/`. The badges come from **`core-utils-badges`** of
  [krm-demo/core-utils](https://github.com/krm-demo/core-utils): until it is on Maven Central, the workflow compiles
  its sources (JDK only, a few seconds) at a pinned commit (`CORE_UTILS_REF`) and runs
  `org.krmdemo.badges.BadgeEndpoints <output dir> <JUnit XML dir> <JaCoCo XML file>`. Pull requests get the site as
  the downloadable artifact `pages`.
- **`plans-math`** adds a demo page (`DemoPage.java`, Thymeleaf) with one picture per test case, kept at
  `/plans-math/`.
- **`ci-report.py` (parked, branch `archive/ci-badges-jbang`, see [archive.md](archive.md)).** A standard-library
  Python script with the same purpose, from before `core-utils-badges` existed.

## Pitfalls

- **One Pages site per repo.** Give every project its own folder (`main/<module>/`, `plans-math/`). Here one
  workflow writes the whole site, so it can replace the `gh-pages` branch on every run (`force_orphan: true`,
  which also stops old pictures piling up in its history). With several writers (as in `core-utils`, where
  releases add their own folders), each must replace only its own folder and keep the rest.
- **One Pages source.** In Settings > Pages it is either "Deploy from a branch" (`gh-pages`, used here and in
  `core-utils`) or "GitHub Actions" (used by the parked `ci.yml`), not both.
- **Public URL.** shields.io fetches the JSON anonymously, so the Pages site must be public.
  For a private repo, use a public Gist or another public place for the two JSON files.
- **Caching.** shields.io caches the badge for a few minutes; a new number does not show at once.
- **Red builds.** Let the tests fail without stopping the build (`-Dmaven.test.failure.ignore=true`), publish the
  reports and badges, and fail the workflow afterwards; then a failing build shows "1 failed" instead of keeping the
  old green number. `build.yml` does this.

## For other repos

The steps are the same everywhere, so they could later become one reusable workflow (for
example in `krm-demo/.github`) that each repo calls with its test command and its Pages folder.
