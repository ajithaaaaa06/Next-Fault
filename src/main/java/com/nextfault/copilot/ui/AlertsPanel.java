package com.nextfault.copilot.ui;

import com.nextfault.copilot.model.Incident;

import javax.swing.*;
import javax.swing.table.*;
import java.awt.*;
import java.awt.event.ActionEvent;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/** Anomaly incident table (timestamp, link, type, severity, state). */
public class AlertsPanel extends JPanel {
    private static final String[] COLS = {"TIMESTAMP", "LINK", "ANOMALY TYPE", "SEVERITY", "STATE", "NEXT ACTION"};
    private final List<Incident> data = new ArrayList<>();
    private final List<Incident> visible = new ArrayList<>();
    private final JTextField search = new JTextField();
    private final JComboBox<String> filter = new JComboBox<>(new String[]{"All incidents", "Active only", "Resolved only"});
    private final AbstractTableModel model = new AbstractTableModel() {
        @Override public int getRowCount() { return visible.size(); }
        @Override public int getColumnCount() { return COLS.length; }
        @Override public String getColumnName(int c) { return COLS[c]; }
        @Override public Object getValueAt(int r, int c) { return visible.get(r); }
    };
    private final JTable table = new JTable(model) {
        @Override protected void paintComponent(Graphics g0) {
            super.paintComponent(g0);
            if (visible.isEmpty()) {
                Graphics2D g = Theme.quality(g0);
                g.setFont(Theme.font(Font.PLAIN, 13f));
                g.setColor(Theme.MUTED);
                String s = data.isEmpty() && loadError != null ? loadError
                        : data.isEmpty() ? "No anomalies in this period — all links nominal"
                        : "No incidents match the current filters";
                g.drawString(s, (getWidth() - g.getFontMetrics().stringWidth(s)) / 2, 60);
                g.dispose();
            }
        }
    };
    private boolean updating;
    private String loadError;

    public AlertsPanel(Consumer<String> onSelectLink) {
        super(new BorderLayout());
        setOpaque(false);
        JPanel toolbar = new JPanel(new BorderLayout(10, 0));
        toolbar.setOpaque(false);
        search.setFont(Theme.font(Font.PLAIN, 12f));
        search.setForeground(Theme.TEXT);
        search.setCaretColor(Theme.CYAN);
        search.setBackground(Theme.CARD_TOP);
        search.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(Theme.BORDER),
                BorderFactory.createEmptyBorder(6, 9, 6, 9)));
        search.setToolTipText("Filter by link, anomaly type or severity");
        filter.setFont(Theme.font(Font.PLAIN, 11.5f));
        filter.setFocusable(false);
        toolbar.add(search, BorderLayout.CENTER);
        toolbar.add(filter, BorderLayout.EAST);
        toolbar.setBorder(BorderFactory.createEmptyBorder(0, 0, 10, 0));
        add(toolbar, BorderLayout.NORTH);

        table.setOpaque(false);
        table.setShowGrid(false);
        table.setIntercellSpacing(new Dimension(0, 0));
        table.setRowHeight(38);
        table.setFillsViewportHeight(true);
        table.setFocusable(false);
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.setDefaultRenderer(Object.class, new CellRenderer());
        table.setAutoResizeMode(JTable.AUTO_RESIZE_ALL_COLUMNS);
        int[] w = {145, 190, 130, 82, 82, 270};
        for (int i = 0; i < w.length; i++) {
            TableColumn tc = table.getColumnModel().getColumn(i);
            tc.setPreferredWidth(w[i]);
            tc.setHeaderRenderer(new HeaderRenderer());
        }
        table.getTableHeader().setReorderingAllowed(false);
        table.getTableHeader().setOpaque(false);
        table.getTableHeader().setPreferredSize(new Dimension(100, 30));
        table.getTableHeader().setBackground(new Color(0, 0, 0, 0));
        table.getSelectionModel().addListSelectionListener(e -> {
            if (updating || e.getValueIsAdjusting()) return;
            int r = table.getSelectedRow();
            if (r >= 0 && r < data.size()) onSelectLink.accept(data.get(r).linkId());
        });
        filter.addActionListener(this::applyFilter);
        search.getDocument().addDocumentListener(new javax.swing.event.DocumentListener() {
            @Override public void insertUpdate(javax.swing.event.DocumentEvent e) { rebuild(); }
            @Override public void removeUpdate(javax.swing.event.DocumentEvent e) { rebuild(); }
            @Override public void changedUpdate(javax.swing.event.DocumentEvent e) { rebuild(); }
        });
        JScrollPane sp = Widgets.scroll(table);
        sp.setColumnHeaderView(table.getTableHeader());
        sp.getColumnHeader().setOpaque(false);
        add(sp, BorderLayout.CENTER);
    }

    public void setIncidents(List<Incident> list) {
        updating = true;
        Incident sel = table.getSelectedRow() >= 0 && table.getSelectedRow() < visible.size() ? visible.get(table.getSelectedRow()) : null;
        data.clear();
        data.addAll(list);
        loadError = null;
        rebuild();
        if (sel != null) {
            for (int i = 0; i < visible.size(); i++) {
                Incident n = visible.get(i);
                if (n.linkId().equals(sel.linkId()) && n.start().equals(sel.start())) {
                    table.setRowSelectionInterval(i, i);
                    break;
                }
            }
        }
        updating = false;
    }

    public void setLoadError(String message) {
        loadError = message;
        table.repaint();
    }

    public void showActiveOnly() {
        filter.setSelectedIndex(1);
        rebuild();
    }

    public void showAll() {
        filter.setSelectedIndex(0);
        rebuild();
    }

    private void applyFilter(ActionEvent event) {
        rebuild();
    }

    private void rebuild() {
        String query = search.getText().trim().toLowerCase();
        int mode = filter.getSelectedIndex();
        visible.clear();
        for (Incident incident : data) {
            if (mode == 1 && !incident.active()) continue;
            if (mode == 2 && incident.active()) continue;
            String haystack = (incident.linkId() + " " + incident.link() + " " + incident.type() + " " + incident.severity())
                    .toLowerCase();
            if (!query.isEmpty() && !haystack.contains(query)) continue;
            visible.add(incident);
        }
        model.fireTableDataChanged();
        table.repaint();
    }

    private static String actionFor(Incident incident) {
        String type = incident.type().toLowerCase();
        if (type.contains("loss") || type.contains("optic")) return "Inspect optical levels and interface errors";
        if (type.contains("congestion") || type.contains("util")) return "Review queue depth and traffic placement";
        if (type.contains("route") || type.contains("flap")) return "Check adjacency and LSP stability";
        return "Review recent counters and neighboring links";
    }

    private static final class HeaderRenderer implements TableCellRenderer {
        @Override public Component getTableCellRendererComponent(JTable t, Object v, boolean s, boolean f, int r, int c) {
            String text = String.valueOf(v);
            return new JComponent() {
                @Override protected void paintComponent(Graphics g0) {
                    Graphics2D g = Theme.quality(g0);
                    g.setColor(Theme.BORDER);
                    g.drawLine(0, getHeight() - 1, getWidth(), getHeight() - 1);
                    Theme.text(g, text, c == 0 ? 6 : 4, 20, Theme.font(Font.BOLD, 10.5f), Theme.DIM);
                    g.dispose();
                }
            };
        }
    }

    private static final class CellRenderer implements TableCellRenderer {
        @Override public Component getTableCellRendererComponent(JTable t, Object v, boolean sel, boolean f, int row, int col) {
            Incident inc = (Incident) v;
            return new JComponent() {
                @Override protected void paintComponent(Graphics g0) {
                    Graphics2D g = Theme.quality(g0);
                    int w = getWidth(), h = getHeight();
                    if (sel) {
                        g.setColor(Theme.alpha(Theme.CYAN, 28));
                        g.fillRect(0, 0, w, h);
                    } else if (row % 2 == 1) {
                        g.setColor(Theme.alpha(Color.WHITE, 7));
                        g.fillRect(0, 0, w, h);
                    }
                    int base = (h + 9) / 2;
                    switch (col) {
                        case 0 -> Theme.text(g, inc.end(), 6, base, Theme.font(Font.PLAIN, 10.5f), Theme.MUTED);
                        case 1 -> {
                            int x = 4 + Theme.text(g, inc.linkId(), 4, base, Theme.font(Font.BOLD, 12.5f), Theme.TEXT);
                            String n = inc.link();
                            g.setFont(Theme.font(Font.PLAIN, 11.5f));
                            FontMetrics fm = g.getFontMetrics();
                            while (x + 8 + fm.stringWidth(n) > w - 4 && n.length() > 5) n = n.substring(0, n.length() - 2);
                            Theme.text(g, n, x + 8, base, Theme.font(Font.PLAIN, 11.5f), Theme.DIM);
                        }
                        case 2 -> Theme.text(g, inc.type(), 4, base, Theme.font(Font.PLAIN, 12.5f), Theme.TEXT);
                        case 3 -> {
                            Color c = Theme.statusColor(inc.severity());
                            String s = inc.severity().toLowerCase();
                            g.setFont(Theme.font(Font.BOLD, 10.5f));
                            FontMetrics fm = g.getFontMetrics();
                            int pw = fm.stringWidth(s) + 18;
                            g.setColor(Theme.alpha(c, 40));
                            g.fillRoundRect(4, h / 2 - 11, pw, 22, 22, 22);
                            g.setColor(Theme.alpha(c, 130));
                            g.drawRoundRect(4, h / 2 - 11, pw, 22, 22, 22);
                            g.setColor(Theme.mix(c, Color.WHITE, .5));
                            g.drawString(s, 13, base - 1);
                        }
                        case 4 -> {
                            Color c = inc.active() ? Theme.RED : Theme.GREEN;
                            g.setColor(c);
                            g.fillOval(6, h / 2 - 3, 6, 6);
                            Theme.text(g, inc.active() ? "Active" : "Resolved", 19, base, Theme.font(Font.PLAIN, 11.5f),
                                    inc.active() ? c : Theme.MUTED);
                        }
                        default -> {
                            Theme.text(g, actionFor(inc), 6, base, Theme.font(Font.PLAIN, 11f), Theme.MUTED);
                        }
                    }
                    g.dispose();
                }
            };
        }
    }
}
