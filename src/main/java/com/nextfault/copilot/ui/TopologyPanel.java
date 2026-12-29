package com.nextfault.copilot.ui;

import com.nextfault.copilot.model.Link;
import com.nextfault.copilot.model.LinkStatus;

import javax.swing.*;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.geom.Point2D;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/** Interactive six-router ring; link labels and state always come from the current status snapshot. */
public final class TopologyPanel extends JComponent {
    private static final int NODE_WIDTH = 78;
    private static final int NODE_HEIGHT = 48;
    private final Consumer<String> onSelect;
    private final Map<String, LinkStatus> statuses = new HashMap<>();
    private String selected = "LK-101";
    private int hoveredLink = -1;

    public TopologyPanel(Consumer<String> onSelect) {
        this.onSelect = onSelect;
        setOpaque(false);
        setPreferredSize(new Dimension(850, 300));
        setMinimumSize(new Dimension(500, 250));
        setToolTipText("");
        addMouseMotionListener(new MouseAdapter() {
            @Override public void mouseMoved(MouseEvent e) {
                int next = edgeAt(e.getPoint());
                if (next != hoveredLink) {
                    hoveredLink = next;
                    setCursor(Cursor.getPredefinedCursor(next >= 0 ? Cursor.HAND_CURSOR : Cursor.DEFAULT_CURSOR));
                    repaint();
                }
            }
        });
        addMouseListener(new MouseAdapter() {
            @Override public void mouseClicked(MouseEvent e) {
                int edge = edgeAt(e.getPoint());
                if (edge >= 0) onSelect.accept(Link.ALL.get(edge).id());
            }
        });
    }

    public void setData(List<LinkStatus> links, String selected) {
        statuses.clear();
        for (LinkStatus link : links) statuses.put(link.linkId(), link);
        this.selected = selected;
        repaint();
    }

    @Override public String getToolTipText(MouseEvent e) {
        int edge = edgeAt(e.getPoint());
        if (edge < 0) return null;
        Link link = Link.ALL.get(edge);
        LinkStatus status = statuses.get(link.id());
        if (status == null) return link.id() + " · waiting for live telemetry";
        return String.format("%s · %s · %.1f ms · %.2f%% loss · %s risk",
                link.id(), link.shortName(), status.latency(), status.loss(),
                status.forecastAvailable() ? status.risk() : "forecast warming");
    }

    @Override protected void paintComponent(Graphics g0) {
        super.paintComponent(g0);
        Graphics2D g = Theme.quality(g0);
        int w = getWidth(), h = getHeight();
        g.setColor(Theme.alpha(Theme.GRID, 80));
        for (int x = 10; x < w; x += 24) {
            for (int y = 8; y < h; y += 24) g.fillOval(x, y, 1, 1);
        }

        Point2D.Double[] nodes = nodes(w, h);
        for (int i = 0; i < Link.ALL.size(); i++) {
            Link link = Link.ALL.get(i);
            LinkStatus status = statuses.get(link.id());
            Color stateColor = status == null ? Theme.DIM : Theme.statusColor(status.status());
            boolean isSelected = link.id().equals(selected);
            Point2D.Double a = nodes[i];
            Point2D.Double b = nodes[(i + 1) % nodes.length];
            g.setStroke(new BasicStroke(isSelected ? 2.4f : 1.5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.setColor(isSelected ? Theme.CYAN : Theme.alpha(stateColor, 185));
            g.draw(new Line2D.Double(a, b));
            drawArrow(g, a, b, 0.36, Theme.alpha(stateColor, 190));
            drawArrow(g, b, a, 0.64, Theme.alpha(stateColor, 190));
            drawLinkLabel(g, link, status, a, b, isSelected, i);
        }
        for (int i = 0; i < nodes.length; i++) drawNode(g, nodes[i], i + 1, nodeColor(i), i);
        g.dispose();
    }

    private Color nodeColor(int node) {
        LinkStatus a = statuses.get(Link.ALL.get((node + Link.ALL.size() - 1) % Link.ALL.size()).id());
        LinkStatus b = statuses.get(Link.ALL.get(node % Link.ALL.size()).id());
        if ((a != null && "critical".equalsIgnoreCase(a.status()))
                || (b != null && "critical".equalsIgnoreCase(b.status()))) return Theme.RED;
        if ((a != null && "degraded".equalsIgnoreCase(a.status()))
                || (b != null && "degraded".equalsIgnoreCase(b.status()))) return Theme.AMBER;
        return a == null && b == null ? Theme.DIM : Theme.GREEN;
    }

    private void drawNode(Graphics2D g, Point2D.Double p, int index, Color state, int nodeIndex) {
        int x = (int) Math.round(p.x - NODE_WIDTH / 2.0);
        int y = (int) Math.round(p.y - NODE_HEIGHT / 2.0);
        g.setColor(Theme.CARD_TOP);
        g.fillRoundRect(x, y, NODE_WIDTH, NODE_HEIGHT, 9, 9);
        g.setColor(Theme.alpha(state, 180));
        g.setStroke(new BasicStroke(1.2f));
        g.drawRoundRect(x, y, NODE_WIDTH, NODE_HEIGHT, 9, 9);
        g.setColor(state);
        g.fillOval(x + 9, y + 12, 7, 7);
        Theme.text(g, "R" + index, x + 23, y + 21, Theme.font(Font.BOLD, 14f), Theme.TEXT);
        Theme.text(g, "SR Linux", x + 23, y + 36, Theme.font(Font.PLAIN, 9.5f), Theme.MUTED);
    }

    private void drawLinkLabel(Graphics2D g, Link link, LinkStatus status, Point2D.Double a,
                               Point2D.Double b, boolean isSelected, int index) {
        double midX = (a.x + b.x) / 2.0;
        double midY = (a.y + b.y) / 2.0;
        double dx = b.x - a.x, dy = b.y - a.y;
        double length = Math.max(1, Math.hypot(dx, dy));
        double nx = -dy / length, ny = dx / length;
        double outward = (index == 0 || index == 1 || index == 2) ? 1 : -1;
        int x = (int) Math.round(midX + nx * outward * 22);
        int y = (int) Math.round(midY + ny * outward * 22);
        int boxW = 122, boxH = 38;
        Color state = status == null ? Theme.DIM : Theme.statusColor(status.status());
        if (hoveredLink == index) {
            g.setColor(Theme.alpha(Theme.CYAN, 22));
            g.fillRoundRect(x - boxW / 2 - 2, y - boxH / 2 - 2, boxW + 4, boxH + 4, 8, 8);
        }
        g.setColor(Theme.CARD);
        g.fillRoundRect(x - boxW / 2, y - boxH / 2, boxW, boxH, 7, 7);
        g.setColor(isSelected ? Theme.CYAN : Theme.BORDER);
        g.drawRoundRect(x - boxW / 2, y - boxH / 2, boxW, boxH, 7, 7);
        Theme.text(g, link.id(), x - boxW / 2 + 8, y - 2, Theme.font(Font.BOLD, 10.5f),
                isSelected ? Theme.CYAN : Theme.TEXT);
        String detail = status == null ? "awaiting samples"
                : String.format("%.1f ms  ·  %.2f%% loss", status.latency(), status.loss());
        Theme.text(g, detail, x - boxW / 2 + 8, y + 12, Theme.font(Font.PLAIN, 9.5f), state);
    }

    private static void drawArrow(Graphics2D g, Point2D.Double from, Point2D.Double to, double at, Color color) {
        double x = from.x + (to.x - from.x) * at;
        double y = from.y + (to.y - from.y) * at;
        double angle = Math.atan2(to.y - from.y, to.x - from.x);
        Graphics2D a = (Graphics2D) g.create();
        a.translate(x, y);
        a.rotate(angle);
        a.setColor(color);
        Path2D p = new Path2D.Double();
        p.moveTo(-4, -3);
        p.lineTo(1, 0);
        p.lineTo(-4, 3);
        a.fill(p);
        a.dispose();
    }

    private Point2D.Double[] nodes(int w, int h) {
        Point2D.Double[] points = new Point2D.Double[Link.ALL.size()];
        double rx = Math.max(150, w * 0.34);
        double ry = Math.max(68, h * 0.32);
        double cx = w / 2.0, cy = h / 2.0;
        for (int i = 0; i < points.length; i++) {
            double angle = -Math.PI / 2 + i * Math.PI * 2 / points.length;
            points[i] = new Point2D.Double(cx + Math.cos(angle) * rx, cy + Math.sin(angle) * ry);
        }
        return points;
    }

    private int edgeAt(Point point) {
        Point2D.Double[] points = nodes(getWidth(), getHeight());
        double nearest = 15;
        int result = -1;
        for (int i = 0; i < Link.ALL.size(); i++) {
            double distance = Line2D.ptSegDist(points[i].x, points[i].y,
                    points[(i + 1) % points.length].x, points[(i + 1) % points.length].y,
                    point.x, point.y);
            if (distance < nearest) {
                nearest = distance;
                result = i;
            }
        }
        return result;
    }
}
