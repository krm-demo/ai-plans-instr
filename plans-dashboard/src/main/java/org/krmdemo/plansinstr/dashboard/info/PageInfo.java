package org.krmdemo.plansinstr.dashboard.info;

import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * What every page of the sse-app says about itself in its footer: the {@link BuildInfo} and the
 * {@link RuntimeInfo}, formatted. Templates reach it as the bean {@code @pageInfo}, so a fragment needs no model
 * attributes and works on every page, the error page included.
 *
 * <p>The texts that age ({@link #liveTexts}: the uptime, "built 5 min ago") go out with every {@code clock} event,
 * so the footer stays current without any script of its own.
 */
public final class PageInfo {

    private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("EEE d MMM yyyy, HH:mm z", Locale.US);
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm:ss", Locale.US);
    private static final DateTimeFormatter SHORT = DateTimeFormatter.ofPattern("EEE d MMM, HH:mm", Locale.US);

    private final BuildInfo build;
    private final RuntimeInfo runtime;
    private final ZoneId zone;

    public PageInfo(BuildInfo build, RuntimeInfo runtime, ZoneId zone) {
        this.build = build;
        this.runtime = runtime;
        this.zone = zone;
    }

    public BuildInfo getBuild() {
        return build;
    }

    public RuntimeInfo getRuntime() {
        return runtime;
    }

    /** "Fri 4 Dec 2026, 11:40 EST"; empty for {@code null}. */
    public String when(Instant at) {
        return at == null ? "" : WHEN.format(at.atZone(zone));
    }

    /** "Fri 4 Dec, 11:40"; empty for {@code null}. */
    public String whenShort(Instant at) {
        return at == null ? "" : SHORT.format(at.atZone(zone));
    }

    /** "18:47:03"; empty for {@code null}. */
    public String time(Instant at) {
        return at == null ? "" : TIME.format(at.atZone(zone));
    }

    /** "branch main" or "tag v1.2.0". */
    public String source() {
        return build.refType() + " " + build.ref();
    }

    /** The texts that change as time goes by, for the {@code clock} events. */
    public Map<String, String> liveTexts(Instant now) {
        Map<String, String> t = new LinkedHashMap<>();
        t.put("uptime", duration(runtime.uptime(now)));
        t.put("builtAgo", build.builtAt() == null ? "" : ago(Duration.between(build.builtAt(), now)));
        t.put("buildId", build.id());
        return t;
    }

    /** The uptime now: "3m 12s". */
    public String uptimeNow() {
        return liveTexts(Instant.now()).get("uptime");
    }

    /** How long ago it was built, now: "5 min ago". */
    public String builtAgoNow() {
        return liveTexts(Instant.now()).get("builtAgo");
    }

    /** "45s", "3m 12s", "2h 05m", "3d 4h". */
    public static String duration(Duration d) {
        long s = Math.max(0, d.toSeconds());
        if (s < 60) {
            return s + "s";
        }
        if (s < 3600) {
            return "%dm %02ds".formatted(s / 60, s % 60);
        }
        if (s < 86400) {
            return "%dh %02dm".formatted(s / 3600, s % 3600 / 60);
        }
        return "%dd %dh".formatted(s / 86400, s % 86400 / 3600);
    }

    /** "just now", "4 min ago", "2 h 5 min ago", "3 days ago". */
    public static String ago(Duration d) {
        long m = Math.max(0, d.toMinutes());
        if (m < 1) {
            return "just now";
        }
        if (m < 60) {
            return m + " min ago";
        }
        if (m < 24 * 60) {
            return (m / 60) + " h " + (m % 60) + " min ago";
        }
        long days = m / (24 * 60);
        return days + (days == 1 ? " day ago" : " days ago");
    }
}
