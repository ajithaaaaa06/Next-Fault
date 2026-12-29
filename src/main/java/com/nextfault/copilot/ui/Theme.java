package com.nextfault.copilot.ui;

import javax.swing.*;
import java.awt.*;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

/** Shared design tokens and painting helpers for NEXT FAULT. */
public final class Theme {
    private Theme() { }

    public static final Color BG = new Color(0x0B1117);
    public static final Color SIDEBAR = new Color(0x0E151C);
    public static final Color CARD = new Color(0x121B23);
    public static final Color CARD_TOP = new Color(0x151F28);
    public static final Color BORDER = new Color(0x25333D);
    public static final Color GRID = new Color(0x202C35);
    public static final Color TEXT = new Color(0xE8EEF1);
    public static final Color MUTED = new Color(0xA2B0B8);
    public static final Color DIM = new Color(0x71818A);

    public static final Color CYAN = new Color(0x4CC9BD);
    public static final Color BLUE = new Color(0x6F9FF2);
    public static final Color VIOLET = new Color(0x9B91D9);
    public static final Color GREEN = new Color(0x58B98B);
    public static final Color AMBER = new Color(0xD6A957);
    public static final Color RED = new Color(0xD96B72);
    public static final Color PINK = new Color(0xB889C7);

    private static final String FAMILY = pickFamily();

    private static String pickFamily() {
        Set<String> have = new HashSet<>(Arrays.asList(
                GraphicsEnvironment.getLocalGraphicsEnvironment().getAvailableFontFamilyNames()));
        for (String f : new String[]{"Segoe UI", "Inter", "SF Pro Text", "Helvetica Neue", "Ubuntu", "Noto Sans", "DejaVu Sans"}) {
            if (have.contains(f)) return f;
        }
        return Font.SANS_SERIF;
    }

    public static Font font(int style, float size) {
        return new Font(FAMILY, style, 1).deriveFont(style, size);
    }

    public static Font displayFont(int style, float size) {
        return new Font("Georgia", style, 1).deriveFont(style, size);
    }

    public static Color alpha(Color c, int a) {
        return new Color(c.getRed(), c.getGreen(), c.getBlue(), Math.max(0, Math.min(255, a)));
    }

    public static Color mix(Color a, Color b, double t) {
        t = Math.max(0, Math.min(1, t));
        return new Color((int) (a.getRed() + (b.getRed() - a.getRed()) * t),
                (int) (a.getGreen() + (b.getGreen() - a.getGreen()) * t),
                (int) (a.getBlue() + (b.getBlue() - a.getBlue()) * t));
    }

    public static Graphics2D quality(Graphics g0) {
        Graphics2D g = (Graphics2D) g0.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        return g;
    }

    public static Color statusColor(String s) {
        if (s == null) return MUTED;
        return switch (s.toLowerCase()) {
            case "healthy", "low", "resolved" -> GREEN;
            case "degraded", "medium" -> AMBER;
            case "critical", "high" -> RED;
            default -> MUTED;
        };
    }

    public static Color riskColor(double p) {
        return p >= 0.70 ? RED : p >= 0.35 ? AMBER : GREEN;
    }

    public static String riskText(double p) {
        return p >= 0.70 ? "HIGH RISK" : p >= 0.35 ? "MEDIUM RISK" : "LOW RISK";
    }

    /** Draws text and returns its width. */
    public static int text(Graphics2D g, String s, int x, int y, Font f, Color c) {
        g.setFont(f);
        g.setColor(c);
        g.drawString(s, x, y);
        return g.getFontMetrics().stringWidth(s);
    }

    public static void installDefaults() {
        try {
            UIManager.setLookAndFeel(UIManager.getCrossPlatformLookAndFeelClassName());
        } catch (Exception ignored) { }
        UIManager.put("ToolTip.background", CARD_TOP);
        UIManager.put("ToolTip.foreground", TEXT);
        UIManager.put("ToolTip.border", BorderFactory.createLineBorder(BORDER));
        UIManager.put("ToolTip.font", font(Font.PLAIN, 12));
        UIManager.put("PopupMenu.background", CARD);
        UIManager.put("PopupMenu.border", BorderFactory.createLineBorder(BORDER));
        UIManager.put("MenuItem.background", CARD);
        UIManager.put("MenuItem.foreground", TEXT);
        UIManager.put("MenuItem.selectionBackground", new Color(0x263B45));
        UIManager.put("MenuItem.selectionForeground", Color.WHITE);
        UIManager.put("MenuItem.font", font(Font.PLAIN, 13));
        UIManager.put("OptionPane.background", CARD);
        UIManager.put("Panel.background", CARD);
        UIManager.put("OptionPane.messageForeground", TEXT);
        UIManager.put("Label.foreground", TEXT);
        UIManager.put("Label.font", font(Font.PLAIN, 13));
        UIManager.put("TextField.background", CARD_TOP);
        UIManager.put("TextField.foreground", TEXT);
        UIManager.put("TextField.caretForeground", CYAN);
        UIManager.put("ComboBox.background", CARD_TOP);
        UIManager.put("ComboBox.foreground", TEXT);
        UIManager.put("ComboBox.selectionBackground", new Color(0x263B45));
        UIManager.put("ComboBox.selectionForeground", TEXT);
        UIManager.put("Table.background", CARD);
        UIManager.put("Table.foreground", TEXT);
        UIManager.put("Table.selectionBackground", new Color(0x20363B));
        UIManager.put("Table.selectionForeground", TEXT);
    }
}
