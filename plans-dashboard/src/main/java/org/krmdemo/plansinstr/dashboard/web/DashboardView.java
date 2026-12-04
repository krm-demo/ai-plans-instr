package org.krmdemo.plansinstr.dashboard.web;

import java.util.Arrays;
import java.util.EnumSet;
import java.util.Locale;
import java.util.Set;

/** The views of the page; the user chooses which ones to see ({@code ?views=main,chart}). */
public enum DashboardView {

    MAIN("Main", "one row per execution"),
    SCALE("Amount-Scale", "amounts on one scale: threshold band, x, A, L"),
    TIMELINE("Time-Line", "durations, throttle and retry waits, moving right to left"),
    CHART("State-chart", "how many executions are in each AuditStatus");

    private final String title;
    private final String hint;

    DashboardView(String title, String hint) {
        this.title = title;
        this.hint = hint;
    }

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    public String title() {
        return title;
    }

    public String hint() {
        return hint;
    }

    /** The views named in {@code ?views=} (comma-separated ids); all of them when absent or empty. */
    public static Set<DashboardView> parse(String views) {
        if (views == null || views.isBlank()) {
            return EnumSet.allOf(DashboardView.class);
        }
        EnumSet<DashboardView> chosen = EnumSet.noneOf(DashboardView.class);
        Arrays.stream(views.split(","))
                .map(String::strip)
                .forEach(id -> Arrays.stream(values()).filter(v -> v.id().equalsIgnoreCase(id)).forEach(chosen::add));
        return chosen.isEmpty() ? EnumSet.allOf(DashboardView.class) : chosen;
    }
}
