package com.nextfault.copilot.ui;

import javax.swing.*;
import java.awt.*;
import java.awt.geom.RoundRectangle2D;

/** Quiet, bordered content surface with a consistent section heading. */
public class Card extends JPanel {
    private static final int PAD = 2;
    private final JPanel header = new JPanel(new BorderLayout());
    private final Color accent;
    private JComponent content;

    public Card(String title, String icon, Color accent) {
        super(new BorderLayout());
        this.accent = accent;
        setOpaque(false);
        setBorder(BorderFactory.createEmptyBorder(PAD + 15, PAD + 17, PAD + 15, PAD + 17));
        header.setOpaque(false);
        header.setBorder(BorderFactory.createEmptyBorder(0, 0, 14, 0));
        JComponent left = new JComponent() {
            @Override public Dimension getPreferredSize() {
                FontMetrics fm = getFontMetrics(Theme.font(Font.BOLD, 14.5f));
                return new Dimension(27 + fm.stringWidth(title), 30);
            }
            @Override protected void paintComponent(Graphics g0) {
                Graphics2D g = Theme.quality(g0);
                Icons.draw(g, icon, 1, 6, 17, accent);
                g.setFont(Theme.font(Font.BOLD, 14.5f));
                g.setColor(Theme.TEXT);
                FontMetrics fm = g.getFontMetrics();
                g.drawString(title, 27, (30 + fm.getAscent() - fm.getDescent()) / 2);
                g.dispose();
            }
        };
        header.add(left, BorderLayout.WEST);
        add(header, BorderLayout.NORTH);
    }

    public void setHeaderRight(JComponent c) {
        header.add(c, BorderLayout.EAST);
    }

    public void setContent(JComponent c) {
        if (content != null) remove(content);
        content = c;
        add(c, BorderLayout.CENTER);
        revalidate();
    }

    @Override
    protected void paintComponent(Graphics g0) {
        Graphics2D g = Theme.quality(g0);
        int w = getWidth() - PAD * 2, h = getHeight() - PAD * 2;
        RoundRectangle2D r = new RoundRectangle2D.Double(PAD, PAD, w, h, 13, 13);
        g.setColor(Theme.CARD);
        g.fill(r);
        g.setColor(Theme.BORDER);
        g.setStroke(new BasicStroke(1f));
        g.draw(r);
        g.setColor(accent);
        g.fillRoundRect(PAD + 1, PAD + 13, 3, 21, 3, 3);
        g.dispose();
        super.paintComponent(g0);
    }
}
