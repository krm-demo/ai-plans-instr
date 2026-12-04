package org.krmdemo.plansinstr.dashboard.web;

import org.junit.jupiter.api.Test;
import org.krmdemo.plansinstr.core.model.enums.AuditStatus;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StateChartSvgTest {

    private final StateChartSvg chart = new StateChartSvg();

    @Test
    void everyStatusHasACountBadgeAndAJavadocLink() {
        String svg = chart.svg();
        for (AuditStatus s : AuditStatus.values()) {
            assertTrue(svg.contains("data-count=\"" + s.name() + "\""), "badge of " + s);
            assertTrue(svg.contains(StateChartSvg.JAVADOC + "#" + s.name()), "link of " + s);
        }
        assertFalse(svg.contains(" th:"), "Thymeleaf attributes left over");   // " th:": "stroke-width:" is fine
        assertFalse(svg.contains("target=\"_top\""));
        assertTrue(svg.startsWith("<svg"));
    }

    @Test
    void itScalesWithThePage() {
        String head = chart.svg().substring(0, chart.svg().indexOf('>'));
        assertTrue(head.contains("viewBox="));
        assertFalse(head.contains(" width="));
        assertFalse(head.contains(" height="));
    }

    @Test
    void boxesComeFromTheDrawing() {
        assertEquals(new StateChartSvg.Box(90, 353, 120, 44), chart.boxes().get("SCHEDULED"));
        assertEquals(new StateChartSvg.Box(67, 462, 166, 25), chart.boxes().get("CHECK_ONE_FAILED"));
        assertEquals(AuditStatus.values().length, chart.boxes().size());
    }
}
