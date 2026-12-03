# Test pages and badges for any repo (JUnit or Jest)

How to give any GitHub repo with JUnit or Jest tests its own **GitHub Pages site of test results**
(tests, coverage, JavaDoc, and for `plans-math` a demo page with one picture per test case), with
README badges that show the numbers and link into that site. No third-party service.

The working example: **https://krm-demo.github.io/ai-plans-instr/plans-math/** (built by
`.github/workflows/plans-math.yml` on every push to `main`). The README badges are only the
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

- **`plans-math` (live, on `main`).** JUnit Jupiter and JaCoCo. `DemoPage.java` reads the
  Surefire reports and `jacoco.csv` and writes `badges/tests.json` and `badges/coverage.json`
  together with the demo page. The Open Test Reporting XML becomes HTML pages with one picture
  per test case. `.github/workflows/plans-math.yml` commits everything to the `gh-pages` branch.
  See [plans-math/README.md](../plans-math/README.md) for the badges.
- **`ci-report.py` (parked, branch `archive/ci-badges-jbang`, see [archive.md](archive.md)).** A standard-library Python script that
  reads Surefire XML and JaCoCo XML and writes the two badges, a one-page report and a Markdown
  summary for the run. Not tied to one project, so it is the better base for other JUnit repos.
  Its `ci.yml` publishes through GitHub Actions Pages instead of the `gh-pages` branch.

## Pitfalls

- **One Pages site per repo.** Give every project its own folder (`plans-math/`, `plans-core/`, …).
  `plans-math.yml` currently publishes with `force_orphan: true` and a whole `./site`, so it
  **replaces the entire `gh-pages` branch** on every run. A second project publishing there would
  be wiped. Before adding one, change it to `destination_dir: plans-math` with `keep_files: true`
  (or let one workflow publish all projects).
- **One Pages source.** In Settings > Pages it is either "Deploy from a branch" (`gh-pages`, used by
  `plans-math`) or "GitHub Actions" (used by the parked `ci.yml`), not both. Pick one for all projects.
- **Public URL.** shields.io fetches the JSON anonymously, so the Pages site must be public.
  For a private repo, use a public Gist or another public place for the two JSON files.
- **Caching.** shields.io caches the badge for a few minutes; a new number does not show at once.
- **Red builds.** Write the badges with `if: always()` (or from a step that runs after failing
  tests) so a failing build shows "3 failed" instead of keeping the old green number.

## For other repos

The steps are the same everywhere, so they could later become one reusable workflow (for
example in `krm-demo/.github`) that each repo calls with its test command and its Pages folder.
