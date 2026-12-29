package com.nextfault.copilot.ui;

import javax.swing.*;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/** Keyboard-accessible sidebar navigation with a single quiet active state. */
public final class NavigationPanel extends JPanel {
    private record Item(String id, String label, String icon) { }

    private static final List<Item> ITEMS = List.of(
            new Item("overview", "Network overview", "dashboard"),
            new Item("links", "MPLS links", "link"),
            new Item("topology", "Network topology", "topology"),
            new Item("telemetry", "Live telemetry", "activity"),
            new Item("predictions", "Predictive analytics", "risk"),
            new Item("alerts", "Anomaly alerts", "alert"),
            new Item("history", "Incident history", "history"),
            new Item("copilot", "AI operations copilot", "bot"),
            new Item("settings", "System settings", "settings"));

    private final List<NavButton> buttons = new ArrayList<>();

    public NavigationPanel(Consumer<String> onSelect) {
        setOpaque(false);
        setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));
        setBorder(BorderFactory.createEmptyBorder(5, 0, 9, 0));
        for (Item item : ITEMS) {
            NavButton button = new NavButton(item);
            button.addActionListener(e -> onSelect.accept(item.id()));
            button.setAlignmentX(LEFT_ALIGNMENT);
            buttons.add(button);
            add(button);
            add(Box.createVerticalStrut(3));
        }
        setActive("overview");
    }

    public void setActive(String id) {
        for (NavButton button : buttons) button.setActive(button.item.id().equals(id));
    }

    private static final class NavButton extends JButton {
        private final Item item;
        private boolean active;
        private boolean hover;

        NavButton(Item item) {
            this.item = item;
            setText(item.label());
            setHorizontalAlignment(SwingConstants.LEFT);
            setFont(Theme.font(Font.PLAIN, 12.5f));
            setForeground(Theme.MUTED);
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setOpaque(false);
            setFocusable(true);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setBorder(BorderFactory.createEmptyBorder());
            setPreferredSize(new Dimension(200, 36));
            setMinimumSize(new Dimension(160, 36));
            setMaximumSize(new Dimension(Integer.MAX_VALUE, 36));
            getAccessibleContext().setAccessibleName(item.label());
            addMouseListener(new MouseAdapter() {
                @Override public void mouseEntered(MouseEvent e) { hover = true; repaint(); }
                @Override public void mouseExited(MouseEvent e) { hover = false; repaint(); }
            });
        }

        void setActive(boolean active) {
            this.active = active;
            setForeground(active ? Theme.TEXT : Theme.MUTED);
            repaint();
        }

        @Override protected void paintComponent(Graphics g0) {
            Graphics2D g = Theme.quality(g0);
            int w = getWidth(), h = getHeight();
            if (active || hover) {
                g.setColor(active ? Theme.alpha(Theme.CYAN, 20) : Theme.alpha(Color.WHITE, 8));
                g.fillRoundRect(0, 0, w - 1, h - 1, 8, 8);
            }
            if (active) {
                g.setColor(Theme.CYAN);
                g.fillRoundRect(0, 7, 3, h - 14, 3, 3);
            }
            Icons.draw(g, item.icon(), 12, 10, 16, active ? Theme.CYAN : Theme.DIM);
            Theme.text(g, item.label(), 39, (h + g.getFontMetrics(Theme.font(Font.PLAIN, 12.5f)).getAscent()) / 2 - 2,
                    Theme.font(active ? Font.BOLD : Font.PLAIN, 12.5f), active ? Theme.TEXT : Theme.MUTED);
            g.dispose();
        }
    }
}
