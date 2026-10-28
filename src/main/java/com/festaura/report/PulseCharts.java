package com.festaura.report;

import com.festaura.dao.PulseDAO;
import com.festaura.service.PulseService;
import org.jfree.chart.ChartFactory;
import org.jfree.chart.JFreeChart;
import org.jfree.chart.axis.CategoryLabelPositions;
import org.jfree.chart.plot.CategoryPlot;
import org.jfree.chart.plot.PlotOrientation;
import org.jfree.chart.renderer.category.BarRenderer;
import org.jfree.data.category.DefaultCategoryDataset;

import java.awt.Color;
import java.awt.image.BufferedImage;
import java.time.format.DateTimeFormatter;
import java.util.List;

/** JFreeChart charts for the Pulse dashboard, rendered to images (no Swing needed on the JavaFX side). */
public final class PulseCharts {

    private static final Color PURPLE = new Color(0x4A, 0x32, 0x67);
    private static final Color CORAL = new Color(0xDE, 0x63, 0x8A);
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("d MMM");

    static {
        System.setProperty("java.awt.headless", "true");
    }

    private PulseCharts() {
    }

    public static JFreeChart registrationTrend(List<PulseDAO.DayCount> days) {
        DefaultCategoryDataset data = new DefaultCategoryDataset();
        int running = 0;
        for (PulseDAO.DayCount d : days) {
            running += d.registrations();
            data.addValue(d.registrations(), "Per day", d.day().format(DAY));
            data.addValue(running, "Cumulative", d.day().format(DAY));
        }
        JFreeChart chart = ChartFactory.createLineChart("Registrations over time", null, "Registrations", data,
                PlotOrientation.VERTICAL, true, false, false);
        style(chart);
        CategoryPlot plot = chart.getCategoryPlot();
        plot.getRenderer().setSeriesPaint(0, CORAL);
        plot.getRenderer().setSeriesPaint(1, PURPLE);
        plot.getDomainAxis().setCategoryLabelPositions(CategoryLabelPositions.UP_45);
        return chart;
    }

    public static JFreeChart collegePoints(List<PulseService.LeaderEntry> top) {
        DefaultCategoryDataset data = new DefaultCategoryDataset();
        // a horizontal bar chart draws the first category at the bottom, so add rank 1 last
        for (int i = top.size() - 1; i >= 0; i--) data.addValue(top.get(i).points(), "Points", top.get(i).college());
        JFreeChart chart = ChartFactory.createBarChart("Top colleges by points", null, "Points", data,
                PlotOrientation.HORIZONTAL, false, false, false);
        style(chart);
        CategoryPlot plot = chart.getCategoryPlot();
        ((BarRenderer) plot.getRenderer()).setSeriesPaint(0, PURPLE);
        ((BarRenderer) plot.getRenderer()).setBarPainter(new org.jfree.chart.renderer.category.StandardBarPainter());
        return chart;
    }

    public static BufferedImage render(JFreeChart chart, int width, int height) {
        return chart.createBufferedImage(width, height);
    }

    private static void style(JFreeChart chart) {
        chart.setBackgroundPaint(new Color(0xF3, 0xD9, 0xE5));
        CategoryPlot plot = chart.getCategoryPlot();
        plot.setBackgroundPaint(new Color(0xFF, 0xF9, 0xFB));
        plot.setRangeGridlinePaint(new Color(0xC6, 0xBA, 0xDE));
        plot.setOutlineVisible(false);
    }
}
