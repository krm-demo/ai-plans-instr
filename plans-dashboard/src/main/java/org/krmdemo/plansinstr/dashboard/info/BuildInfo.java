package org.krmdemo.plansinstr.dashboard.info;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.Properties;

/**
 * Where the running sse-app comes from: the repository, the commit, the workflow run that built it.
 *
 * <p>Read from {@value #RESOURCE}, which th-tool renders from the template
 * {@code plans-dashboard/src/build/build-info.properties} in {@code dashboard-deploy.yml}. A jar built without it
 * (on a laptop, in the tests) is a {@link #local local build}.
 *
 * @param repo          {@code krm-demo/ai-plans-instr}
 * @param serverUrl     {@code https://github.com}
 * @param refType       {@code branch} or {@code tag}
 * @param ref           the branch or the tag the commit was built from
 * @param sha           the full commit hash; empty for a local build
 * @param commitTime    when the commit was made; may be {@code null}
 * @param commitSubject the first line of the commit message
 * @param commitAuthor  who made the commit
 * @param workflow      the GitHub Actions workflow that built it
 * @param runId         its run id (for the link)
 * @param runNumber     its run number (what people say: "run #42")
 * @param runAttempt    the attempt of that run
 * @param actor         who started the run
 * @param runner        the runner's OS, architecture and host
 * @param builtAt       when the build-info was rendered; may be {@code null}
 * @param builtWith     the tool that rendered it
 */
public record BuildInfo(
        String repo, String serverUrl, String refType, String ref, String sha,
        Instant commitTime, String commitSubject, String commitAuthor,
        String workflow, String runId, String runNumber, String runAttempt, String actor,
        String runner, Instant builtAt, String builtWith) {

    /** Where th-tool's output lands in the jar. */
    public static final String RESOURCE = "/META-INF/plans-dashboard/build-info.properties";

    /** The repository this sse-app lives in. */
    public static final String DEFAULT_REPO = "krm-demo/ai-plans-instr";

    /** The build-info of this jar, or a local build when there is none. */
    public static BuildInfo fromClasspath(Instant fallbackBuiltAt) {
        try (InputStream in = BuildInfo.class.getResourceAsStream(RESOURCE)) {
            if (in == null) {
                return local(fallbackBuiltAt);
            }
            Properties p = new Properties();
            p.load(new InputStreamReader(in, StandardCharsets.UTF_8));
            return fromProperties(p, fallbackBuiltAt);
        } catch (IOException e) {
            return local(fallbackBuiltAt);
        }
    }

    /** From the rendered properties. */
    public static BuildInfo fromProperties(Properties p, Instant fallbackBuiltAt) {
        Instant builtAt = instant(p.getProperty("built-at"));
        return new BuildInfo(
                text(p, "repo", DEFAULT_REPO),
                text(p, "server-url", "https://github.com"),
                text(p, "ref-type", "branch"),
                text(p, "ref", "local"),
                text(p, "sha", ""),
                instant(p.getProperty("commit-time")),
                text(p, "commit-subject", ""),
                text(p, "commit-author", ""),
                text(p, "workflow", ""),
                text(p, "run-id", ""),
                text(p, "run-number", ""),
                text(p, "run-attempt", ""),
                text(p, "actor", ""),
                text(p, "runner", ""),
                builtAt != null ? builtAt : fallbackBuiltAt,
                text(p, "built-with", ""));
    }

    /** A jar built without a build-info: on a laptop or in the tests. */
    public static BuildInfo local(Instant builtAt) {
        return new BuildInfo(DEFAULT_REPO, "https://github.com", "branch", "local", "", null, "", "",
                "", "", "", "", "", "", builtAt, "Maven, no build-info");
    }

    /** Built by a workflow, with a commit. */
    public boolean isCi() {
        return !sha.isEmpty();
    }

    /** Built from a tag ({@code v1.2.0}), not from a branch. */
    public boolean isTag() {
        return "tag".equals(refType);
    }

    /** What identifies the build: two pages with different ids show different versions. */
    public String id() {
        return isCi() ? sha + "/" + runId + "/" + runAttempt : "local";
    }

    /** The first 7 characters of the commit hash. */
    public String shortSha() {
        return sha.length() > 7 ? sha.substring(0, 7) : sha;
    }

    /** {@code ai-plans-instr}. */
    public String repoName() {
        int slash = repo.indexOf('/');
        return slash < 0 ? repo : repo.substring(slash + 1);
    }

    public String repoUrl() {
        return serverUrl + "/" + repo;
    }

    /** The branch or the tag on GitHub. */
    public String refUrl() {
        return isTag() ? repoUrl() + "/releases/tag/" + ref : repoUrl() + "/tree/" + ref;
    }

    /** The commit on GitHub; the repository for a local build. */
    public String commitUrl() {
        return isCi() ? repoUrl() + "/commit/" + sha : repoUrl();
    }

    /** The workflow run on GitHub; empty for a local build. */
    public String runUrl() {
        return runId.isEmpty() ? "" : repoUrl() + "/actions/runs/" + runId
                + (runAttempt.isEmpty() || "1".equals(runAttempt) ? "" : "/attempts/" + runAttempt);
    }

    /** The source tree of the dashboard module at this commit. */
    public String moduleUrl() {
        return repoUrl() + "/tree/" + (isCi() ? sha : "main") + "/plans-dashboard";
    }

    private static String text(Properties p, String key, String fallback) {
        String v = p.getProperty(key);
        return v == null || v.isBlank() ? fallback : v.strip();
    }

    /** ISO-8601 with or without an offset or zone; a time without a zone is UTC. {@code null} when unreadable. */
    static Instant instant(String s) {
        if (s == null || s.isBlank()) {
            return null;
        }
        String v = s.strip();
        try {
            return Instant.parse(v);
        } catch (RuntimeException ignored) {
            // the next form
        }
        try {
            return OffsetDateTime.parse(v).toInstant();
        } catch (RuntimeException ignored) {
            // the next form
        }
        try {
            return ZonedDateTime.parse(v).toInstant();
        } catch (RuntimeException ignored) {
            // the next form
        }
        try {
            return LocalDateTime.parse(v).toInstant(ZoneOffset.UTC);
        } catch (RuntimeException ignored) {
            return null;
        }
    }
}
