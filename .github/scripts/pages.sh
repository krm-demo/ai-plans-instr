#!/usr/bin/env bash
# Assembles the GitHub Pages site of this repository from the build results, into <site dir>:
#
#   index.html                      the landing page
#   main/index.html                 every module with its numbers
#   main/<module>/tests/            test results (JUnit's Open Test Reporting, as HTML), one folder per report
#   main/<module>/coverage/         JaCoCo coverage report
#   main/<module>/apidocs/          JavaDoc (when the module has some)
#   main/<module>/badges/           tests.json and coverage.json, shields.io endpoints for the README badges
#   plans-math/                     the demo page of plans-math, at the address it always had
#
# The badge numbers come from core-utils-badges (krm-demo/core-utils), compiled from its sources by the
# workflow: pass the folder of its classes as <badges classes>.
#
# Usage (from the repo root, after: mvn verify javadoc:javadoc):
#   .github/scripts/pages.sh <site dir> <badges classes>
set -euo pipefail

SITE=${1:?site dir}
BADGES=${2:?classes of core-utils-badges}
SHA=${GITHUB_SHA:-$(git rev-parse HEAD)}
REPO=${GITHUB_REPOSITORY:-krm-demo/ai-plans-instr}

rm -rf "$SITE"
mkdir -p "$SITE/main"
touch "$SITE/.nojekyll"

# Open Test Reporting XML -> HTML (the converter is the exec execution of the parent pom)
otr_html() {
  mvn -B -q -N exec:java@open-test-html -Dotr.xml="$1" -Dotr.html="$2"
}

modules=$(sed -n 's|.*<module>\(.*\)</module>.*|\1|p' pom.xml)

{
  echo '<!DOCTYPE html><html lang="en"><head><meta charset="utf-8"><title>ai-plans-instr: reports of main</title></head><body>'
  echo "<h1>ai-plans-instr: reports of main</h1>"
  echo "<p>commit <a href=\"https://github.com/$REPO/commit/$SHA\"><code>${SHA:0:8}</code></a></p><ul>"
} > "$SITE/main/index.html"

for m in $modules; do
  out="$SITE/main/$m"
  mkdir -p "$out/tests"

  # test results: one HTML page per Open Test Reporting XML (plans-math has two: tech and demo)
  links=""
  for dir in "$m"/target/open-test-report/*/; do
    [ -d "$dir" ] || continue
    kind=$(basename "$dir")
    xml=$(find "$dir" -name 'open-test-report*.xml' | head -1)      # JUnit may write it into a subfolder
    [ -n "$xml" ] || continue
    mkdir -p "$out/tests/$kind"
    # the attachments (pictures) next to the XML, which the HTML page links to. The XML names each attachment by a
    # path relative to itself, and the HTML page links to it by a path relative to the page: so the page is made
    # from the copy of the XML that lies next to the copied pictures, else its links lead back into target/
    cp -r "$(dirname "$xml")"/. "$out/tests/$kind/"
    copy="$out/tests/$kind/$(basename "$xml")"
    otr_html "$PWD/$copy" "$PWD/$out/tests/$kind/index.html"
    rm -f "$out/tests/$kind"/open-test-report*.xml
    { grep -o '[.a-zA-Z/_-]*junit-jupiter/[^"]\{0,30\}' "$out/tests/$kind/index.html" | head -2 | sed "s|^|TMP-LINK $m/$kind: |"; } || true   # TEMPORARY
    links="$links<li><a href=\"$kind/\">$kind</a></li>"
  done
  printf '<!DOCTYPE html><html lang="en"><head><meta charset="utf-8"><title>%s: tests</title></head><body><h1>%s: test results</h1><ul>%s</ul></body></html>\n' \
    "$m" "$m" "${links:-<li>no tests</li>}" > "$out/tests/index.html"

  if [ -d "$m/target/site/jacoco" ]; then cp -r "$m/target/site/jacoco" "$out/coverage"; fi
  if [ -d "$m/target/reports/apidocs" ]; then cp -r "$m/target/reports/apidocs" "$out/apidocs"; fi

  java -cp "$BADGES" org.krmdemo.badges.BadgeEndpoints \
    "$out/badges" "$m/target/surefire-reports" "$m/target/site/jacoco/jacoco.xml"

  tests=$(jq -r .message "$out/badges/tests.json")
  coverage=$(jq -r .message "$out/badges/coverage.json")
  docs=""
  if [ -d "$out/apidocs" ]; then docs=" · <a href=\"$m/apidocs/\">JavaDoc</a>"; fi
  echo "<li><b>$m</b>: <a href=\"$m/tests/\">tests</a> ($tests) · <a href=\"$m/coverage/\">coverage</a> ($coverage)$docs</li>" \
    >> "$SITE/main/index.html"
  if [ -n "${GITHUB_STEP_SUMMARY:-}" ]; then echo "- **$m**: $tests · coverage $coverage" >> "$GITHUB_STEP_SUMMARY"; fi
done

# plans-math: the demo page (DemoPage, EquilibDocs) with its reports, at the address it always had
P="$SITE/plans-math"
if [ -d plans-math/target/pages/plans-math ]; then
  mkdir -p "$P"
  cp -r plans-math/target/pages/plans-math/. "$P/"
  cp -r "$SITE/main/plans-math/tests" "$P/tests"
  cp -r "$SITE/main/plans-math/coverage" "$P/jacoco"
  if [ -d "$SITE/main/plans-math/apidocs" ]; then cp -r "$SITE/main/plans-math/apidocs" "$P/apidocs"; fi
  cp "$SITE/main/plans-math/badges/"*.json "$P/badges/"      # the same numbers, made by core-utils-badges
  echo '</ul><h2>Demo</h2><ul><li><a href="../plans-math/">plans-math</a>: Balances Equilibrium, interactive</li>' \
    >> "$SITE/main/index.html"
fi
echo '</ul></body></html>' >> "$SITE/main/index.html"

cat > "$SITE/index.html" <<'HTML'
<!DOCTYPE html><html lang="en"><head><meta charset="utf-8"><title>ai-plans-instr</title></head><body>
<h1>ai-plans-instr</h1>
<ul>
<li><a href="main/">Reports of main</a>: tests, coverage and JavaDoc of every module</li>
<li><a href="plans-math/">plans-math</a>: Balances Equilibrium, the demo page</li>
</ul>
</body></html>
HTML

echo "site assembled in $SITE"
