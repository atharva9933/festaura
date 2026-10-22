package com.festaura.service;

import com.festaura.dao.PulseDAO;
import com.festaura.report.PulseCharts;
import org.junit.jupiter.api.Test;

import java.awt.image.BufferedImage;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PulseServiceTest {

    private static PulseDAO.CollegeRow college(String name, int regs, int attended, int f, int s, int t) {
        return new PulseDAO.CollegeRow(name, regs, regs, attended, f, s, t);
    }

    @Test
    void pointsWeightPodiumsAndAttendance() {
        var ranked = PulseService.rank(List.of(college("A", 10, 5, 1, 0, 0), college("B", 10, 12, 0, 1, 1)));
        assertEquals("B", ranked.get(0).college());   // 6 + 3 + 12 attended = 21
        assertEquals(21, ranked.get(0).points());
        assertEquals("A", ranked.get(1).college());   // 10 + 5 attended = 15
        assertEquals(15, ranked.get(1).points());
    }

    @Test
    void higherTotalWinsAndTiesShareARank() {
        var ranked = PulseService.rank(List.of(
                college("Zeta", 5, 4, 0, 0, 0), college("Alpha", 5, 4, 0, 0, 0), college("Top", 5, 20, 0, 0, 0)));
        assertEquals("Top", ranked.get(0).college());
        assertEquals(1, ranked.get(0).rank());
        assertEquals("Alpha", ranked.get(1).college());   // ties sort by name
        assertEquals(2, ranked.get(1).rank());
        assertEquals(2, ranked.get(2).rank());
    }

    @Test
    void inactiveCollegesAreLeftOut() {
        var ranked = PulseService.rank(List.of(college("Idle", 0, 0, 0, 0, 0), college("Busy", 3, 0, 0, 0, 0)));
        assertEquals(1, ranked.size());
        assertEquals("Busy", ranked.get(0).college());
    }

    @Test
    void heatmapPivotsVenuesAndSlotsAndSumsSharedSlots() {
        LocalDate d1 = LocalDate.of(2026, 9, 10);
        LocalDate d2 = d1.plusDays(1);
        var map = PulseService.heatmap(List.of(
                new PulseDAO.SlotLoad("Hall", d1, LocalTime.of(9, 0), 30),
                new PulseDAO.SlotLoad("Hall", d1, LocalTime.of(9, 0), 20),
                new PulseDAO.SlotLoad("Lab", d2, LocalTime.of(14, 0), 10)));

        assertEquals(List.of("Hall", "Lab"), map.venues());
        assertEquals(List.of("10 Sep 09:00", "11 Sep 14:00"), map.slots());
        assertEquals(50, map.values()[0][0]);
        assertEquals(-1, map.values()[0][1]);
        assertEquals(-1, map.values()[1][0]);
        assertEquals(10, map.values()[1][1]);
        assertEquals(50, map.max());
    }

    @Test
    void emptyHeatmapIsEmpty() {
        var map = PulseService.heatmap(List.of());
        assertTrue(map.venues().isEmpty());
        assertEquals(0, map.max());
    }

    @Test
    void noFestMeansNoSnapshot() {
        PulseDAO dao = new PulseDAO() {
            @Override public Integer currentFestId() { return null; }
        };
        PulseService service = new PulseService(dao);
        assertNull(service.snapshot());
        assertTrue(service.leaderboard().isEmpty());
    }

    @Test
    void chartsRenderToImages() {
        BufferedImage trend = PulseCharts.render(PulseCharts.registrationTrend(List.of(
                new PulseDAO.DayCount(LocalDate.of(2026, 8, 1), 5), new PulseDAO.DayCount(LocalDate.of(2026, 8, 2), 9))), 400, 250);
        BufferedImage bars = PulseCharts.render(PulseCharts.collegePoints(PulseService.rank(List.of(college("A", 1, 3, 0, 0, 0)))), 400, 250);
        assertEquals(400, trend.getWidth());
        assertEquals(250, bars.getHeight());
    }
}
