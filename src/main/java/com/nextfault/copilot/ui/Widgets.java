package com.nextfault.copilot.ui;

import javax.swing.*;
import javax.swing.plaf.basic.BasicScrollBarUI;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.RoundRectangle2D;

/** Small custom-painted building blocks. */
public final class Widgets {
    private Widgets() { }

    /** Flat primary or outlined action button. */
    public static class RoundButton extends JButton {
        private final boolean primary;
        private final String icon;
        private boolean hover;
        private Color accent = Theme.CYAN;

        public RoundButton(String text, String icon, boolean primary) {
            super(text);
            this.primary = primary;
            this.icon = icon;
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setOpaque(false);
            setForeground(Theme.TEXT);
            setFont(Theme.font(Font.BOLD, 12.5f));
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setMargin(new Insets(0, 0, 0, 0));
            addMouseListener(new MouseAdapter() {
                @Override public void mouseEntered(MouseEvent e) { hover = true; repaint(); }
                @Override public void mouseExited(MouseEvent e) { hover = false; repaint(); }
            });
        }

        public RoundButton accent(Color c) {
            this.accent = c;
            return this;
        }

        @Override
        public Dimension getPreferredSize() {
            FontMetrics fm = getFontMetrics(getFont());
            int w = fm.stringWidth(getText()) + 28 + (icon != null ? 22 : 0);
            return new Dimension(Math.max(w, 60), 36);
        }

        @Override
        protected void paintComponent(Graphics g0) {
            Graphics2D g = Theme.quality(g0);
            int w = getWidth(), h = getHeight();
            RoundRectangle2D shape = new RoundRectangle2D.Double(0.5, 0.5, w - 1, h - 1, 12, 12);
            Color txt = Theme.TEXT;
            if (!isEnabled()) {
                g.setColor(Theme.alpha(Theme.DIM, 90));
                g.fill(shape);
                txt = Theme.DIM;
            } else if (primary) {
                g.setColor(hover ? Theme.mix(Theme.CYAN, Color.WHITE, .13) : Theme.CYAN);
                g.fill(shape);
                txt = Color.WHITE;
            } else {
                g.setColor(hover ? Theme.alpha(accent, 32) : Theme.alpha(accent, 15));
                g.fill(shape);
                g.setColor(Theme.alpha(accent, hover ? 190 : 100));
                g.setStroke(new BasicStroke(1.2f));
                g.draw(shape);
                txt = hover ? Color.WHITE : Theme.mix(accent, Color.WHITE, .55);
            }
            FontMetrics fm = g.getFontMetrics(getFont());
            int tw = fm.stringWidth(getText());
            int iw = icon != null ? 18 : 0;
            int gap = icon != null && !getText().isEmpty() ? 6 : 0;
            int x = (w - (tw + iw + gap)) / 2;
            if (icon != null) {
                Icons.draw(g, icon, x, (h - 16) / 2.0, 16, txt);
                x += iw + gap - 2;
            }
            g.setFont(getFont());
            g.setColor(txt);
            g.drawString(getText(), x, (h + fm.getAscent() - fm.getDescent()) / 2);
            g.dispose();
        }
    }

    /** Rounded text field with placeholder. */
    public static class RoundTextField extends JTextField {
        private final String placeholder;

        public RoundTextField(String placeholder) {
            this.placeholder = placeholder;
            setOpaque(false);
            setForeground(Theme.TEXT);
            setCaretColor(Theme.CYAN);
            setSelectionColor(Theme.alpha(Theme.CYAN, 90));
            setFont(Theme.font(Font.PLAIN, 13.5f));
            setBorder(BorderFactory.createEmptyBorder(8, 14, 8, 14));
        }

        @Override
        protected void paintComponent(Graphics g0) {
            Graphics2D g = Theme.quality(g0);
            RoundRectangle2D r = new RoundRectangle2D.Double(0.5, 0.5, getWidth() - 1, getHeight() - 1, 12, 12);
            g.setColor(Theme.CARD_TOP);
            g.fill(r);
            g.setColor(isFocusOwner() ? Theme.alpha(Theme.CYAN, 190) : Theme.BORDER);
            g.setStroke(new BasicStroke(1.2f));
            g.draw(r);
            g.dispose();
            super.paintComponent(g0);
            if (getText().isEmpty()) {
                Graphics2D t = Theme.quality(g0);
                t.setFont(getFont());
                t.setColor(Theme.DIM);
                FontMetrics fm = t.getFontMetrics();
                t.drawString(placeholder, getInsets().left, (getHeight() + fm.getAscent() - fm.getDescent()) / 2);
                t.dispose();
            }
        }
    }

    /** Coloured pill with optional glowing dot. */
    public static class Pill extends JComponent {
        private String text;
        private Color color;
        private final boolean dot;

        public Pill(String text, Color color, boolean dot) {
            this.text = text;
            this.color = color;
            this.dot = dot;
            setFont(Theme.font(Font.BOLD, 11.5f));
        }

        public void set(String text, Color color) {
            if (text.equals(this.text) && color.equals(this.color)) return;
            this.text = text;
            this.color = color;
            revalidate();
            repaint();
        }

        @Override
        public Dimension getPreferredSize() {
            FontMetrics fm = getFontMetrics(getFont());
            return new Dimension(fm.stringWidth(text) + (dot ? 40 : 26), 28);
        }

        @Override
        protected void paintComponent(Graphics g0) {
            Graphics2D g = Theme.quality(g0);
            int w = getWidth(), h = getHeight();
            RoundRectangle2D r = new RoundRectangle2D.Double(0.5, 0.5, w - 1, h - 1, h, h);
            g.setColor(Theme.alpha(color, 30));
            g.fill(r);
            g.setColor(Theme.alpha(color, 120));
            g.setStroke(new BasicStroke(1f));
            g.draw(r);
            int x = 13;
            if (dot) {
                g.setColor(Theme.alpha(color, 60));
                g.fillOval(x - 3, h / 2 - 7, 14, 14);
                g.setColor(color);
                g.fillOval(x + 1, h / 2 - 3, 6, 6);
                x += 18;
            }
            g.setFont(getFont());
            g.setColor(Theme.mix(color, Color.WHITE, .45));
            FontMetrics fm = g.getFontMetrics();
            g.drawString(text, x, (h + fm.getAscent() - fm.getDescent()) / 2);
            g.dispose();
        }
    }

    /** Thin dark scroll bar. */
    public static class DarkScrollBarUI extends BasicScrollBarUI {
        @Override protected void configureScrollBarColors() {
            thumbColor = Theme.alpha(Color.WHITE, 40);
            trackColor = new Color(0, 0, 0, 0);
        }
        @Override protected JButton createDecreaseButton(int o) { return zero(); }
        @Override protected JButton createIncreaseButton(int o) { return zero(); }
        private JButton zero() {
            JButton b = new JButton();
            b.setPreferredSize(new Dimension(0, 0));
            return b;
        }
        @Override protected void paintTrack(Graphics g, JComponent c, Rectangle r) { }
        @Override protected void paintThumb(Graphics g0, JComponent c, Rectangle r) {
            if (r.isEmpty()) return;
            Graphics2D g = Theme.quality(g0);
            g.setColor(isThumbRollover() ? Theme.alpha(Color.WHITE, 80) : thumbColor);
            g.fillRoundRect(r.x + 2, r.y + 2, r.width - 4, r.height - 4, 8, 8);
            g.dispose();
        }
    }

    public static JScrollPane scroll(Component view) {
        JScrollPane sp = new JScrollPane(view);
        sp.setOpaque(false);
        sp.getViewport().setOpaque(false);
        sp.setBorder(BorderFactory.createEmptyBorder());
        sp.getVerticalScrollBar().setUI(new DarkScrollBarUI());
        sp.getVerticalScrollBar().setPreferredSize(new Dimension(10, 0));
        sp.getHorizontalScrollBar().setUI(new DarkScrollBarUI());
        sp.getHorizontalScrollBar().setPreferredSize(new Dimension(0, 10));
        sp.getVerticalScrollBar().setUnitIncrement(14);
        sp.getVerticalScrollBar().setOpaque(false);
        sp.getHorizontalScrollBar().setOpaque(false);
        sp.setViewportBorder(null);
        return sp;
    }
}
