package com.nextfault.copilot.ui;

import com.nextfault.copilot.model.TelemetryPoint;
import org.jfree.chart.ChartFactory;
import org.jfree.chart.ChartPanel;
import org.jfree.chart.JFreeChart;
import org.jfree.chart.axis.DateAxis;
import org.jfree.chart.axis.NumberAxis;
import org.jfree.chart.plot.ValueMarker;
import org.jfree.chart.plot.XYPlot;
import org.jfree.chart.renderer.xy.XYAreaRenderer;
import org.jfree.chart.renderer.xy.XYLineAndShapeRenderer;
import org.jfree.data.time.Second;
import org.jfree.data.time.TimeSeries;
import org.jfree.data.time.TimeSeriesCollection;

import javax.swing.*;
import java.awt.*;
import java.text.DecimalFormat;
import java.text.SimpleDateFormat;
import java.time.ZoneId;
import java.util.Date;
import java.util.List;

/** Four live JFreeChart tiles: bandwidth, latency, packet loss, jitter. */
public class TelemetryPanel extends JPanel {
    private static final int MAX_POINTS = 90;
    private String emptyMessage = "Waiting for telemetry samples";
    private final Tile bw = new Tile("BANDWIDTH", "Mbps", Theme.CYAN, true, "0.00", Double.NaN);
    private final Tile lat = new Tile("LATENCY", "ms", Theme.BLUE, false, "0.0", 80);
    private final Tile loss = new Tile("PACKET LOSS", "%", Theme.VIOLET, false, "0.00", 2.5);
    private final Tile jit = new Tile("JITTER", "ms", Theme.CYAN, false, "0.0", Double.NaN);

    public TelemetryPanel() {
        super(new GridLayout(2, 2, 14, 10));
        setOpaque(false);
        add(bw);
        add(lat);
        add(loss);
        add(jit);
    }

    public void clear() {
        bw.clear();
        lat.clear();
        loss.clear();
        jit.clear();
        setEmptyMessage("Waiting for telemetry samples");
    }

    public void setEmptyMessage(String message) {
        emptyMessage = message;
        bw.setEmptyMessage(message);
        lat.setEmptyMessage(message);
        loss.setEmptyMessage(message);
        jit.setEmptyMessage(message);
    }

    public void setUnavailable(String message) {
        setEmptyMessage(message);
    }

    public void add(List<TelemetryPoint> pts) {
        if (pts.isEmpty()) return;
        setEmptyMessage("Waiting for telemetry samples");
        bw.series.setNotify(false);
        lat.series.setNotify(false);
        loss.series.setNotify(false);
        jit.series.setNotify(false);
        for (TelemetryPoint p : pts) {
            Second second = new Second(Date.from(p.ts().atZone(ZoneId.systemDefault()).toInstant()));
            bw.series.addOrUpdate(second, p.bandwidthMbps());
            lat.series.addOrUpdate(second, p.latencyMs());
            loss.series.addOrUpdate(second, p.packetLossPct());
            jit.series.addOrUpdate(second, p.jitterMs());
        }
        TelemetryPoint last = pts.get(pts.size() - 1);
        bw.series.setNotify(true);
        lat.series.setNotify(true);
        loss.series.setNotify(true);
        jit.series.setNotify(true);
        bw.setValue(String.format("%.2f", last.bandwidthMbps()), Theme.TEXT);
        lat.setValue(String.format("%.1f", last.latencyMs()), last.latencyMs() >= 80 ? Theme.RED : last.latencyMs() >= 45 ? Theme.AMBER : Theme.TEXT);
        loss.setValue(String.format("%.2f", last.packetLossPct()), last.packetLossPct() >= 2.5 ? Theme.RED : last.packetLossPct() >= 1 ? Theme.AMBER : Theme.TEXT);
        jit.setValue(String.format("%.1f", last.jitterMs()), last.jitterMs() >= 6 ? Theme.RED : last.jitterMs() >= 3.5 ? Theme.AMBER : Theme.TEXT);
    }

    /** One titled chart. */
    private static final class Tile extends JPanel {
        final TimeSeries series;
        private final String title, unit;
        private final Color color;
        private String value = "-";
        private Color valueColor = Theme.TEXT;
        private String emptyMessage = "Waiting for telemetry samples";

        Tile(String title, String unit, Color color, boolean area, String fmt, double threshold) {
            super(new BorderLayout());
            this.title = title;
            this.unit = unit;
            this.color = color;
            setOpaque(false);
            series = new TimeSeries(title);
            series.setMaximumItemCount(MAX_POINTS);
            TimeSeriesCollection ds = new TimeSeriesCollection(series);
            JFreeChart ch = ChartFactory.createTimeSeriesChart(null, null, null, ds, false, false, false);
            ch.setBackgroundPaint(null);
            ch.setAntiAlias(true);
            ch.setTextAntiAlias(true);
            XYPlot p = ch.getXYPlot();
            p.setBackgroundPaint(null);
            p.setOutlineVisible(false);
            p.setRangeGridlinePaint(Theme.GRID);
            p.setRangeGridlineStroke(new BasicStroke(1f));
            p.setDomainGridlinePaint(Theme.alpha(Theme.GRID, 120));
            p.setDomainGridlineStroke(new BasicStroke(1f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_ROUND, 1f, new float[]{3, 5}, 0));
            DateAxis dx = (DateAxis) p.getDomainAxis();
            dx.setDateFormatOverride(new SimpleDateFormat("HH:mm:ss"));
            dx.setTickLabelPaint(Theme.DIM);
            dx.setTickLabelFont(Theme.font(Font.PLAIN, 10f));
            dx.setAxisLineVisible(false);
            dx.setTickMarksVisible(false);
            NumberAxis ry = (NumberAxis) p.getRangeAxis();
            ry.setTickLabelPaint(Theme.DIM);
            ry.setTickLabelFont(Theme.font(Font.PLAIN, 10f));
            ry.setAxisLineVisible(false);
            ry.setTickMarksVisible(false);
            ry.setNumberFormatOverride(new DecimalFormat(fmt));
            ry.setAutoRangeIncludesZero(true);
            if (area) {
                XYAreaRenderer ar = new XYAreaRenderer(XYAreaRenderer.AREA);
                ar.setSeriesPaint(0, Theme.alpha(color, 38));
                p.setRenderer(0, ar);
                p.setDataset(1, ds);
                XYLineAndShapeRenderer lr = new XYLineAndShapeRenderer(true, false);
                lr.setSeriesPaint(0, color);
                lr.setSeriesStroke(0, new BasicStroke(2.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                p.setRenderer(1, lr);
            } else {
                XYLineAndShapeRenderer lr = new XYLineAndShapeRenderer(true, false);
                lr.setSeriesPaint(0, color);
                lr.setSeriesStroke(0, new BasicStroke(2.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                p.setRenderer(0, lr);
            }
            if (!Double.isNaN(threshold)) {
                ValueMarker m = new ValueMarker(threshold);
                m.setPaint(Theme.alpha(Theme.RED, 150));
                m.setStroke(new BasicStroke(1.2f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_ROUND, 1f, new float[]{5, 4}, 0));
                p.addRangeMarker(m);
            }
            ChartPanel cp = new ChartPanel(ch, false) {
                @Override public void paintComponent(Graphics g0) {
                    super.paintComponent(g0);
                    if (series.isEmpty()) {
                        Graphics2D g = Theme.quality(g0);
                        String text = emptyMessage;
                        g.setFont(Theme.font(Font.PLAIN, 11.5f));
                        g.setColor(Theme.DIM);
                        g.drawString(text, Math.max(8, (getWidth() - g.getFontMetrics().stringWidth(text)) / 2),
                                Math.max(22, getHeight() / 2));
                        g.dispose();
                    }
                }
            };
            cp.setOpaque(false);
            cp.setPopupMenu(null);
            cp.setDomainZoomable(false);
            cp.setRangeZoomable(false);
            cp.setMouseWheelEnabled(false);
            cp.setMinimumDrawWidth(10);
            cp.setMinimumDrawHeight(10);
            cp.setMaximumDrawWidth(4000);
            cp.setMaximumDrawHeight(3000);
            cp.setPreferredSize(new Dimension(200, 100));
            JComponent head = new JComponent() {
                @Override public Dimension getPreferredSize() { return new Dimension(100, 26); }
                @Override protected void paintComponent(Graphics g0) {
                    Graphics2D g = Theme.quality(g0);
                    g.setColor(color);
                    g.fillRoundRect(0, 6, 4, 14, 3, 3);
                    int x = 11 + Theme.text(g, title, 11, 18, Theme.font(Font.BOLD, 10.5f), Theme.MUTED);
                    String v = value;
                    g.setFont(Theme.font(Font.BOLD, 17f));
                    FontMetrics fm = g.getFontMetrics();
                    g.setFont(Theme.font(Font.PLAIN, 11f));
                    int uw = g.getFontMetrics().stringWidth(" " + unit);
                    int vx = getWidth() - fm.stringWidth(v) - uw - 2;
                    Theme.text(g, v, vx, 19, Theme.font(Font.BOLD, 17f), valueColor);
                    Theme.text(g, " " + unit, vx + fm.stringWidth(v), 19, Theme.font(Font.PLAIN, 11f), Theme.DIM);
                    g.dispose();
                }
            };
            add(head, BorderLayout.NORTH);
            add(cp, BorderLayout.CENTER);
        }

        void setValue(String v, Color c) {
            value = v;
            valueColor = c;
            repaint();
        }

        void clear() {
            series.clear();
            value = "-";
            valueColor = Theme.TEXT;
            repaint();
        }

        void setEmptyMessage(String message) {
            emptyMessage = message;
            repaint();
        }
    }
}
