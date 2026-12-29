package com.nextfault.copilot.ui;

import javax.swing.*;
import java.awt.*;
import java.awt.geom.Arc2D;

/** Animated half-circle gauge showing a fault probability. */
public class GaugePanel extends JComponent {
    private final String caption;
    private double target, shown;
    private boolean available = true;
    private final Timer anim;

    public GaugePanel(String caption) {
        this.caption = caption;
        anim = new Timer(16, e -> {
            double d = target - shown;
            if (Math.abs(d) < 0.002) {
                shown = target;
                ((Timer) e.getSource()).stop();
            } else {
                shown += d * 0.14;
            }
            repaint();
        });
    }

    public void setValue(double p) {
        available = true;
        target = Math.max(0, Math.min(1, p));
        if (!anim.isRunning()) anim.start();
    }

    public void setUnavailable() {
        available = false;
        if (anim.isRunning()) anim.stop();
        target = 0;
        shown = 0;
        repaint();
    }

    @Override
    public Dimension getPreferredSize() {
        return new Dimension(190, 130);
    }

    @Override
    protected void paintComponent(Graphics g0) {
        Graphics2D g = Theme.quality(g0);
        int w = getWidth(), h = getHeight();
        int size = Math.min(w - 16, (h - 34) * 2);
        int th = Math.max(12, size / 11);
        int cx = w / 2, cy = h - 30;
        double rad = size / 2.0 - th / 2.0;
        // track
        g.setStroke(new BasicStroke(th, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.setColor(new Color(0x1B2747));
        g.draw(new Arc2D.Double(cx - rad, cy - rad, rad * 2, rad * 2, 180, -180, Arc2D.OPEN));
        // value arc (colour follows the risk)
        Color c = available ? Theme.riskColor(shown) : Theme.DIM;
        double sweep = 180 * shown;
        if (available && sweep > 0.5) {
            g.setColor(Theme.alpha(c, 55));
            g.setStroke(new BasicStroke(th + 8, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.draw(new Arc2D.Double(cx - rad, cy - rad, rad * 2, rad * 2, 180, -sweep, Arc2D.OPEN));
            g.setStroke(new BasicStroke(th, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.setColor(c);
            g.draw(new Arc2D.Double(cx - rad, cy - rad, rad * 2, rad * 2, 180, -sweep, Arc2D.OPEN));
        }
        // numbers
        String pct = available ? Math.round(shown * 100) + "%" : "—";
        g.setFont(Theme.font(Font.BOLD, Math.max(22f, size / 5.2f)));
        FontMetrics fm = g.getFontMetrics();
        g.setColor(Theme.TEXT);
        g.drawString(pct, cx - fm.stringWidth(pct) / 2, cy - 2);
        String risk = available ? Theme.riskText(shown) : "NOT TRAINED";
        g.setFont(Theme.font(Font.BOLD, 10.5f));
        fm = g.getFontMetrics();
        g.setColor(c);
        g.drawString(risk, cx - fm.stringWidth(risk) / 2, cy + 15);
        g.setFont(Theme.font(Font.PLAIN, 11.5f));
        fm = g.getFontMetrics();
        g.setColor(Theme.MUTED);
        g.drawString(caption, cx - fm.stringWidth(caption) / 2, h - 3);
        g.dispose();
    }
}
