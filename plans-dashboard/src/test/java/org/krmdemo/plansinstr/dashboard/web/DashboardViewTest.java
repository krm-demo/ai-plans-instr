package org.krmdemo.plansinstr.dashboard.web;

import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertEquals;

class DashboardViewTest {

    @Test
    void idsAreTheUrlFragments() {
        assertEquals("main scale timeline chart",
                String.join(" ", Arrays.stream(DashboardView.values()).map(DashboardView::id).toList()));
        assertEquals(DashboardView.MAIN, DashboardView.DEFAULT);
    }
}
