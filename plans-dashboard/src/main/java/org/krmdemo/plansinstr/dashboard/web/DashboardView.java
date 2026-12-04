package org.krmdemo.plansinstr.dashboard.web;

import java.util.Locale;

/**
 * The views of the page, shown one at a time as tabs. The chosen one lives in the URL's fragment
 * ({@code #scale}), which never reaches the server: the browser shows it with CSS {@code :target} alone, so a
 * view can be bookmarked or shared, and Back goes to the previous view. Without a fragment the page shows
 * {@link #DEFAULT}. Every view gets every event, whichever is shown.
 */
public enum DashboardView {

    MAIN("Main", "one row per execution"),
    SCALE("Amount-Scale", "amounts on one scale: threshold band, x, A, L"),
    TIMELINE("Time-Line", "durations, throttle and retry waits, moving right to left"),
    CHART("State-chart", "how many executions are in each AuditStatus");

    /** The view of a URL without a fragment. */
    public static final DashboardView DEFAULT = MAIN;

    private final String title;
    private final String hint;

    DashboardView(String title, String hint) {
        this.title = title;
        this.hint = hint;
    }

    /** The element id and the URL fragment: {@code main}, {@code scale}, {@code timeline}, {@code chart}. */
    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    public String title() {
        return title;
    }

    public String hint() {
        return hint;
    }
}
