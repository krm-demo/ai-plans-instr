package org.krmdemo.plansinstr.dashboard.web;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class TimeRangeTest {

    @Test
    void fromTheQuery() {
        assertEquals(TimeRange.DAY, TimeRange.parse(null));
        assertEquals(TimeRange.DAY, TimeRange.parse("year"));
        assertEquals(TimeRange.HOUR, TimeRange.parse(" Hour "));
        assertEquals(TimeRange.MONTH, TimeRange.parse("month"));
        assertEquals("fromWeek", TimeRange.WEEK.textKey());
        assertEquals("fromDay", TimeRange.DAY.textKey());
    }
}
