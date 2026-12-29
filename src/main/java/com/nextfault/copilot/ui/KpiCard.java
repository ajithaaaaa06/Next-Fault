package com.nextfault.copilot.ui;

import javax.swing.*;
import java.awt.*;
import java.awt.geom.RoundRectangle2D;

/** Compact metric tile with clear value, unit context and a restrained accent. */
public class KpiCard extends JComponent {
    private final String label, icon;
    private final Color accent;
    private String value = "-", hint = "";
    private Color valueColor = Theme.TEXT;

    public KpiCard(String label, String icon, Color accent) {
        this.label = label;
        this.icon = icon;
        this.accent = accent;
        setPreferredSize(new Dimension(250, 104));
        setMinimumSize(new Dimension(170, 94));
    }

    public void set(String value, String hint, Color valueColor) {
        if (value.equals(this.value) && hint.equals(this.hint) && valueColor.equals(this.valueColor)) return;
        this.value = value;
        this.hint = hint;
        this.valueColor = valueColor;
        repaint();
    }

    @Override
    protected void paintComponent(Graphics g0) {
        Graphics2D g = Theme.quality(g0);
        int w = getWidth() - 2, h = getHeight() - 2;
        RoundRectangle2D r = new RoundRectangle2D.Double(1, 1, w, h, 12, 12);
        g.setColor(Theme.CARD);
        g.fill(r);
        g.setColor(Theme.BORDER);
        g.draw(r);
        g.setColor(accent);
        g.fillRoundRect(1, 13, 3, h - 26, 3, 3);
        Icons.draw(g, icon, w - 29, 14, 16, Theme.alpha(accent, 190));
        Theme.text(g, label.toUpperCase(), 17, 26, Theme.font(Font.BOLD, 10.5f), Theme.MUTED);
        Theme.text(g, value, 17, Math.min(60, h - 37), Theme.font(Font.BOLD, 26f), valueColor);
        if (!hint.isEmpty()) {
            g.setFont(Theme.font(Font.PLAIN, 11.5f));
            String clipped = hint;
            FontMetrics fm = g.getFontMetrics();
            while (fm.stringWidth(clipped) > w - 34 && clipped.length() > 5) clipped = clipped.substring(0, clipped.length() - 2);
            if (!clipped.equals(hint)) clipped += "…";
            Theme.text(g, clipped, 17, h - 12, Theme.font(Font.PLAIN, 11.5f), Theme.DIM);
        }
        g.dispose();
    }
}
