package com.nextfault.copilot.ui;

import com.nextfault.copilot.model.Link;
import com.nextfault.copilot.model.LinkStatus;

import javax.swing.*;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.RoundRectangle2D;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/** Sidebar list of all links with live status dot, utilisation bar and risk. */
public class LinkListPanel extends JPanel {
    private final Map<String, Row> rows = new HashMap<>();
    private String selected;
    private final Consumer<String> onSelect;

    public LinkListPanel(Consumer<String> onSelect) {
        this.onSelect = onSelect;
        setOpaque(false);
        setLayout(new GridLayout(Link.ALL.size(), 1, 0, 4));
        setAlignmentY(Component.TOP_ALIGNMENT);
        for (Link l : Link.ALL) {
            Row r = new Row(l);
            rows.put(l.id(), r);
            add(r);
        }
    }

    public void select(String id) {
        selected = id;
        repaintAll();
    }

    public void update(List<LinkStatus> list) {
        for (LinkStatus s : list) {
            Row r = rows.get(s.linkId());
            if (r != null) r.status = s;
        }
        repaintAll();
    }

    private void repaintAll() {
        for (Row r : rows.values()) r.repaint();
    }

    private final class Row extends JComponent {
        final Link link;
        LinkStatus status;
        boolean hover;

        Row(Link link) {
            this.link = link;
            setPreferredSize(new Dimension(220, 48));
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setToolTipText(link.id() + " · " + link.name());
            addMouseListener(new MouseAdapter() {
                @Override public void mouseClicked(MouseEvent e) { onSelect.accept(link.id()); }
                @Override public void mouseEntered(MouseEvent e) { hover = true; repaint(); }
                @Override public void mouseExited(MouseEvent e) { hover = false; repaint(); }
            });
        }

        @Override
        protected void paintComponent(Graphics g0) {
            Graphics2D g = Theme.quality(g0);
            int w = getWidth(), h = getHeight();
            boolean sel = link.id().equals(selected);
            RoundRectangle2D r = new RoundRectangle2D.Double(0.5, 0.5, w - 1, h - 1, 14, 14);
            if (sel) {
                g.setColor(Theme.alpha(Theme.CYAN, 18));
                g.fill(r);
                g.setColor(Theme.alpha(Theme.CYAN, 125));
                g.draw(r);
            } else if (hover) {
                g.setColor(Theme.alpha(Color.WHITE, 7));
                g.fill(r);
            }
            Color sc = status == null ? Theme.DIM : Theme.statusColor(status.status());
            g.setColor(sc);
            g.fillOval(12, 14, 7, 7);
            Theme.text(g, link.id(), 27, 21, Theme.font(Font.BOLD, 12f), Theme.TEXT);
            Theme.text(g, "Link " + link.alias(), 27 + g.getFontMetrics().stringWidth(link.id()) + 7, 21,
                    Theme.font(Font.PLAIN, 10.5f), Theme.DIM);
            String name = link.shortName();
            g.setFont(Theme.font(Font.PLAIN, 11.5f));
            FontMetrics fm = g.getFontMetrics();
            while (fm.stringWidth(name) > w - 42 - 12 && name.length() > 6) name = name.substring(0, name.length() - 2);
            if (!name.equals(link.shortName())) name += "..";
            Theme.text(g, name, 27, 37, Theme.font(Font.PLAIN, 10.5f), Theme.MUTED);
            double u = status == null ? 0 : Math.min(1, status.util());
            int bx = 27, by = h - 5, bw = w - 39;
            g.setColor(Theme.GRID);
            g.fillRoundRect(bx, by, bw, 3, 3, 3);
            g.setColor(u > .85 ? Theme.RED : u > .7 ? Theme.AMBER : Theme.CYAN);
            g.fillRoundRect(bx, by, (int) (bw * u), 3, 3, 3);
            if (status != null) {
                String t = status.forecastAvailable() ? Math.round(status.p15() * 100) + "%" : "—";
                Color rc = status.forecastAvailable() ? Theme.riskColor(status.p15()) : Theme.DIM;
                g.setFont(Theme.font(Font.BOLD, 12f));
                fm = g.getFontMetrics();
                int bwid = fm.stringWidth(t) + 14;
                g.setColor(Theme.alpha(rc, 22));
                g.fillRoundRect(w - bwid - 7, 8, bwid, 19, 7, 7);
                g.setColor(rc);
                g.drawString(t, w - bwid, 22);
            }
            g.dispose();
        }
    }
}
