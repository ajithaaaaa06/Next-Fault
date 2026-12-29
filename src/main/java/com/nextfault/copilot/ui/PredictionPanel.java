package com.nextfault.copilot.ui;

import com.nextfault.copilot.model.LinkStatus;

import javax.swing.*;
import java.awt.*;

/** Probability, trend and evidence-based next step for the currently selected link. */
public final class PredictionPanel extends JPanel {
    private final GaugePanel next15 = new GaugePanel("15-minute horizon");
    private final GaugePanel next30 = new GaugePanel("30-minute horizon");
    private final SparkPanel trend = new SparkPanel();
    private final JLabel linkName = new JLabel("Select a link to inspect its forecast");
    private final JLabel linkState = new JLabel("WAITING FOR DATA");
    private final JLabel recommendation = new JLabel("<html><b>Recommended action</b><br>Forecast context will appear here.</html>");

    public PredictionPanel() {
        super(new BorderLayout(0, 10));
        setOpaque(false);

        JPanel summary = new JPanel(new BorderLayout(10, 0));
        summary.setOpaque(false);
        linkName.setFont(Theme.font(Font.BOLD, 13f));
        linkName.setForeground(Theme.TEXT);
        linkState.setFont(Theme.font(Font.BOLD, 9.5f));
        summary.add(linkName, BorderLayout.CENTER);
        summary.add(linkState, BorderLayout.EAST);
        add(summary, BorderLayout.NORTH);

        JPanel gauges = new JPanel(new GridLayout(1, 2, 14, 0));
        gauges.setOpaque(false);
        gauges.add(next15);
        gauges.add(next30);
        add(gauges, BorderLayout.CENTER);

        JPanel lower = new JPanel(new GridLayout(1, 2, 18, 0));
        lower.setOpaque(false);
        lower.add(trend);
        recommendation.setFont(Theme.font(Font.PLAIN, 11.5f));
        recommendation.setForeground(Theme.MUTED);
        lower.add(recommendation);
        add(lower, BorderLayout.SOUTH);
    }

    public void setStatus(LinkStatus status) {
        if (status == null) {
            linkName.setText("Select a link to inspect its forecast");
            linkState.setText("WAITING FOR DATA");
            linkState.setForeground(Theme.DIM);
            next15.setUnavailable();
            next30.setUnavailable();
            recommendation.setText("<html><b>Recommended action</b><br>Forecast context will appear here.</html>");
            return;
        }
        linkName.setText(status.linkId() + "  ·  " + status.shortName());
        if (!status.forecastAvailable()) {
            linkState.setText("REAL-DATA FORECAST WARMING");
            linkState.setForeground(Theme.DIM);
            next15.setUnavailable();
            next30.setUnavailable();
            recommendation.setText("<html><b>Recommended action</b><br>"
                    + "Live telemetry is being collected. Forecasting remains unavailable until the lab "
                    + "contains enough real fault examples.</html>");
            return;
        }
        linkState.setText(Theme.riskText(status.p15()));
        linkState.setForeground(Theme.riskColor(status.p15()));
        next15.setValue(status.p15());
        next30.setValue(status.p30());
        recommendation.setText("<html><b>Recommended action</b><br>" + actionFor(status) + "</html>");
    }

    public void setHistory(double[] values) {
        trend.setData(values == null ? new double[0] : values);
    }

    public void setHistoryUnavailable() {
        trend.setEmptyMessage("Prediction history unavailable");
    }

    private static String actionFor(LinkStatus status) {
        if (status.p15() >= 0.70 || "critical".equalsIgnoreCase(status.status())) {
            return "Review the affected path now; confirm alternate routing and inspect recent interface alarms.";
        }
        if (status.loss() >= 1.0) return "Inspect optical levels and interface error counters on this link.";
        if (status.util() >= 0.80) return "Review queue depth and capacity; consider shifting traffic if congestion persists.";
        if (status.latency() >= 80) return "Compare hop-by-hop delay and check for route or adjacency changes.";
        if (status.p15() >= 0.35 || "degraded".equalsIgnoreCase(status.status())) {
            return "Keep this link under observation and review its recent telemetry trend.";
        }
        return "No immediate action. Continue monitoring the live counters and forecast trend.";
    }
}
