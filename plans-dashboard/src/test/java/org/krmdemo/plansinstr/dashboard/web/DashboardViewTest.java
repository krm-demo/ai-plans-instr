package org.krmdemo.plansinstr.dashboard.web;

import org.junit.jupiter.api.Test;

import java.util.EnumSet;

import static org.junit.jupiter.api.Assertions.assertEquals;

class DashboardViewTest {

    @Test
    void viewsFromTheQuery() {
        assertEquals(EnumSet.allOf(DashboardView.class), DashboardView.parse(null));
        assertEquals(EnumSet.allOf(DashboardView.class), DashboardView.parse("nothing"));
        assertEquals(EnumSet.of(DashboardView.MAIN, DashboardView.CHART), DashboardView.parse(" chart, MAIN "));
    }
}
