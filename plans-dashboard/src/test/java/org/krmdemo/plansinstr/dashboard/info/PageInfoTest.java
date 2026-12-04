package org.krmdemo.plansinstr.dashboard.info;

import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PageInfoTest {

    @Test
    void durationsAndAges() {
        assertEquals("45s", PageInfo.duration(Duration.ofSeconds(45)));
        assertEquals("3m 05s", PageInfo.duration(Duration.ofSeconds(185)));
        assertEquals("2h 05m", PageInfo.duration(Duration.ofMinutes(125)));
        assertEquals("3d 4h", PageInfo.duration(Duration.ofHours(76)));
        assertEquals("just now", PageInfo.ago(Duration.ofSeconds(30)));
        assertEquals("4 min ago", PageInfo.ago(Duration.ofMinutes(4)));
        assertEquals("2 h 5 min ago", PageInfo.ago(Duration.ofMinutes(125)));
        assertEquals("1 day ago", PageInfo.ago(Duration.ofHours(30)));
    }

    @Test
    void liveTexts() {
        Instant built = Instant.parse("2026-12-04T16:00:00Z");
        RuntimeInfo rt = RuntimeInfo.detect(false);
        PageInfo pi = new PageInfo(BuildInfo.local(built), rt, ZoneId.of("America/New_York"));
        Map<String, String> t = pi.liveTexts(built.plus(Duration.ofMinutes(5)));
        assertEquals("5 min ago", t.get("builtAgo"));
        assertEquals("local", t.get("buildId"));
        assertTrue(t.get("uptime").endsWith("s") || t.get("uptime").endsWith("m") || t.get("uptime").endsWith("h"));
        assertEquals("Fri 4 Dec 2026, 11:00 EST", pi.when(built));
        assertEquals("branch local", pi.source());
        assertEquals("local", rt.platform());
        assertTrue(rt.where().startsWith("local "));
    }
}
