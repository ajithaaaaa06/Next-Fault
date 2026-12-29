package com.nextfault.copilot.ui;

import javax.swing.*;
import java.awt.*;
import java.awt.geom.Path2D;

/** Tiny area chart of the predicted risk history. */
public class SparkPanel extends JComponent {
    private double[] data = new double[0];
    private String emptyMessage = "Collecting prediction history…";

    public void setData(double[] d) {
        this.data = d;
        emptyMessage = "Collecting prediction history…";
        repaint();
    }

    public void setEmptyMessage(String message) {
        data = new double[0];
        emptyMessage = message;
        repaint();
    }

    @Override
    public Dimension getPreferredSize() {
        return new Dimension(200, 56);
    }

    @Override
    protected void paintComponent(Graphics g0) {
        Graphics2D g = Theme.quality(g0);
        int w = getWidth(), h = getHeight();
        g.setFont(Theme.font(Font.BOLD, 10f));
        g.setColor(Theme.MUTED);
        g.drawString("RISK TREND (15 MIN)", 0, 10);
        int top = 18, bottom = h - 2;
        // threshold line at 70 %
        g.setColor(Theme.alpha(Theme.RED, 60));
        g.setStroke(new BasicStroke(1f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_ROUND, 1f, new float[]{4, 4}, 0));
        int ty = (int) (bottom - 0.7 * (bottom - top));
        g.drawLine(0, ty, w, ty);
        if (data.length < 2) {
            g.setColor(Theme.DIM);
            g.setFont(Theme.font(Font.PLAIN, 11f));
            FontMetrics fm = g.getFontMetrics();
            g.drawString(emptyMessage, Math.max(0, (w - fm.stringWidth(emptyMessage)) / 2), (top + bottom) / 2);
            g.dispose();
            return;
        }
        Path2D line = new Path2D.Double();
        for (int i = 0; i < data.length; i++) {
            double x = i * (w - 2.0) / (data.length - 1) + 1;
            double y = bottom - data[i] * (bottom - top);
            if (i == 0) line.moveTo(x, y); else line.lineTo(x, y);
        }
        double last = data[data.length - 1];
        Color c = Theme.riskColor(last);
        Path2D area = new Path2D.Double(line);
        area.lineTo(w - 1, bottom);
        area.lineTo(1, bottom);
        area.closePath();
        g.setPaint(new GradientPaint(0, top, Theme.alpha(c, 90), 0, bottom, Theme.alpha(c, 0)));
        g.fill(area);
        g.setPaint(c);
        g.setStroke(new BasicStroke(2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.draw(line);
        g.fillOval(w - 5, (int) (bottom - last * (bottom - top)) - 3, 7, 7);
        g.dispose();
    }
}
