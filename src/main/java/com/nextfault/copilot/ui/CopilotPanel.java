package com.nextfault.copilot.ui;

import com.nextfault.copilot.model.AskResult;
import com.nextfault.copilot.model.LinkStatus;

import javax.swing.*;
import java.awt.*;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.geom.RoundRectangle2D;
import java.util.ArrayList;
import java.util.List;

/** Natural-language chat with the local copilot (Llama 3 via Ollama, rules-engine fallback). */
public class CopilotPanel extends JPanel {
    /** Blocking call into the AI engine - always invoked off the UI thread. */
    public interface Asker {
        AskResult ask(String question, String contextLink) throws Exception;
    }

    private static final String[] SUGGESTIONS = {
            "Why is Link A degrading?", "Top anomalies, last 6 hours",
            "Which link is most at risk?", "Network summary"};

    private final Asker asker;
    private final Messages messages = new Messages();
    private final JScrollPane scroll;
    private final Widgets.RoundTextField input = new Widgets.RoundTextField("Ask about link health, risk or incidents…");
    private final Widgets.RoundButton send = new Widgets.RoundButton("Ask", "send", true);
    private final JLabel contextLine = new JLabel("NETWORK CONTEXT  ·  Waiting for live link data");
    private TypingRow typing;
    private boolean busy;
    private String contextLink;

    public CopilotPanel(Asker asker) {
        super(new BorderLayout(0, 10));
        this.asker = asker;
        setOpaque(false);

        contextLine.setFont(Theme.font(Font.BOLD, 10.5f));
        contextLine.setForeground(Theme.MUTED);
        contextLine.setBorder(BorderFactory.createEmptyBorder(0, 0, 2, 0));
        add(contextLine, BorderLayout.NORTH);

        scroll = Widgets.scroll(messages);
        scroll.setVerticalScrollBarPolicy(ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED);
        scroll.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        add(scroll, BorderLayout.CENTER);

        JPanel south = new JPanel(new BorderLayout(0, 9));
        south.setOpaque(false);
        JPanel chips = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        chips.setOpaque(false);
        for (String s : SUGGESTIONS) {
            Widgets.RoundButton b = new Widgets.RoundButton(s, null, false).accent(Theme.VIOLET);
            b.setFont(Theme.font(Font.PLAIN, 10.5f));
            b.setPreferredSize(new Dimension(b.getPreferredSize().width, 28));
            b.addActionListener(e -> submit(s));
            chips.add(b);
        }
        JPanel row = new JPanel(new BorderLayout(8, 0));
        row.setOpaque(false);
        input.setPreferredSize(new Dimension(100, 38));
        row.add(input, BorderLayout.CENTER);
        row.add(send, BorderLayout.EAST);
        south.add(chips, BorderLayout.NORTH);
        south.add(row, BorderLayout.SOUTH);
        add(south, BorderLayout.SOUTH);

        input.addActionListener(e -> submit(input.getText()));
        send.addActionListener(e -> submit(input.getText()));

        addMessage("Hi! I'm your **offline** MPLS copilot. Ask me why a link is degrading, what the top anomalies are, "
                + "or which link is most likely to fail next. Answers use the local network context and stay on this machine.", false, null);
    }

    public void setContext(LinkStatus status) {
        setContext(status, status == null ? null : status.linkId());
    }

    public void setContext(LinkStatus status, String selectedLink) {
        contextLink = selectedLink;
        if (status == null) {
            contextLine.setText(selectedLink == null
                    ? "NETWORK CONTEXT  ·  Waiting for live link data"
                    : "NETWORK CONTEXT  ·  " + selectedLink + "  ·  waiting for live metrics");
            contextLine.setForeground(Theme.DIM);
            return;
        }
        contextLine.setText(String.format("NETWORK CONTEXT  ·  %s  ·  %s  ·  %.1f ms  ·  %.2f%% loss",
                status.linkId(), status.status().toUpperCase(), status.latency(), status.loss()));
        contextLine.setForeground(Theme.MUTED);
    }

    private void submit(String q) {
        q = q == null ? "" : q.trim();
        if (q.isEmpty() || busy) return;
        busy = true;
        input.setText("");
        send.setEnabled(false);
        addMessage(q, true, null);
        String selectedLink = contextLink;
        typing = new TypingRow();
        messages.add(typing);
        scrollDown();
        final String question = q;
        new SwingWorker<AskResult, Void>() {
            @Override protected AskResult doInBackground() throws Exception {
                return asker.ask(question, selectedLink);
            }
            @Override protected void done() {
                typing.stop();
                messages.remove(typing);
                try {
                    AskResult r = get();
                    addMessage(r.answer(), false, r.engine() + (r.seconds() > 0 ? "  -  " + r.seconds() + " s" : ""));
                } catch (Exception ex) {
                    Throwable cause = ex.getCause() == null ? ex : ex.getCause();
                    String detail = cause.getMessage();
                    addMessage("The copilot request failed: " + (detail == null || detail.isBlank()
                            ? cause.getClass().getSimpleName() : detail), false, "request error");
                }
                busy = false;
                send.setEnabled(true);
                input.requestFocusInWindow();
            }
        }.execute();
    }

    private void addMessage(String text, boolean user, String meta) {
        messages.add(new Bubble(text, user, meta));
        scrollDown();
    }

    private void scrollDown() {
        messages.revalidate();
        SwingUtilities.invokeLater(() -> {
            JScrollBar bar = scroll.getVerticalScrollBar();
            bar.setValue(bar.getMaximum());
        });
    }

    // ------------------------------------------------------------------ list of rows
    private static final class Messages extends JPanel implements Scrollable {
        Messages() {
            setOpaque(false);
            setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));
            setBorder(BorderFactory.createEmptyBorder(2, 0, 2, 6));
            addComponentListener(new ComponentAdapter() {
                @Override public void componentResized(ComponentEvent e) {
                    for (Component c : getComponents()) c.invalidate();
                    revalidate();
                }
            });
        }
        @Override public Dimension getPreferredScrollableViewportSize() { return getPreferredSize(); }
        @Override public int getScrollableUnitIncrement(Rectangle r, int o, int d) { return 16; }
        @Override public int getScrollableBlockIncrement(Rectangle r, int o, int d) { return 80; }
        @Override public boolean getScrollableTracksViewportWidth() { return true; }
        @Override public boolean getScrollableTracksViewportHeight() { return false; }
    }

    /** One chat bubble drawn by hand (own word-wrap, so layout is exact). */
    private static final class Bubble extends JComponent {
        private static final int PADX = 13, PADY = 10, LINE = 19, AVATAR = 32;
        private final String text, meta;
        private final boolean user;
        private List<String> lines = new ArrayList<>();
        private int lastW = -1;

        Bubble(String text, boolean user, String meta) {
            this.text = text.replace("**", "");
            this.user = user;
            this.meta = meta;
        }

        private int rowWidth() {
            Container p = getParent();
            return p != null && p.getWidth() > 60 ? p.getWidth() - 6 : 420;
        }

        private int maxBubble(int rw) {
            return (int) ((rw - (user ? 0 : AVATAR + 8)) * 0.94);
        }

        private void wrap(int rw) {
            if (rw == lastW) return;
            lastW = rw;
            lines = new ArrayList<>();
            FontMetrics fm = getFontMetrics(Theme.font(Font.PLAIN, 13f));
            int max = maxBubble(rw) - PADX * 2;
            for (String para : text.split("\n")) {
                String p = para.startsWith("- ") ? "\u2022 " + para.substring(2) : para;
                if (p.isBlank()) {
                    lines.add("");
                    continue;
                }
                StringBuilder cur = new StringBuilder();
                String indent = p.startsWith("\u2022 ") ? "   " : "";
                for (String word : p.split(" ")) {
                    String test = cur.length() == 0 ? word : cur + " " + word;
                    if (fm.stringWidth(test) > max && cur.length() > 0) {
                        lines.add(cur.toString());
                        cur = new StringBuilder(indent + word);
                    } else {
                        cur = new StringBuilder(test);
                    }
                }
                lines.add(cur.toString());
            }
        }

        private int textWidth() {
            FontMetrics fm = getFontMetrics(Theme.font(Font.PLAIN, 13f));
            int w = 0;
            for (String l : lines) w = Math.max(w, fm.stringWidth(l));
            return w;
        }

        @Override public Dimension getPreferredSize() {
            wrap(rowWidth());
            int h = lines.size() * LINE + PADY * 2 + 8 + (meta != null ? 16 : 0);
            return new Dimension(rowWidth(), h);
        }

        @Override public Dimension getMaximumSize() {
            return new Dimension(Integer.MAX_VALUE, getPreferredSize().height);
        }

        @Override protected void paintComponent(Graphics g0) {
            Graphics2D g = Theme.quality(g0);
            int rw = getWidth();
            wrap(rw);
            int bw = Math.min(maxBubble(rw), textWidth() + PADX * 2 + 2);
            int bh = lines.size() * LINE + PADY * 2;
            int x = user ? rw - bw : AVATAR + 8;
            int y = 4;
            RoundRectangle2D r = new RoundRectangle2D.Double(x, y, bw, bh, 16, 16);
            if (user) {
                g.setColor(Theme.mix(Theme.CYAN, Theme.CARD_TOP, .22));
                g.fill(r);
            } else {
                g.setColor(Theme.CARD_TOP);
                g.fill(r);
                g.setColor(Theme.BORDER);
                g.draw(r);
                g.setColor(Theme.alpha(Theme.VIOLET, 50));
                g.fillOval(0, y, AVATAR, AVATAR);
                Icons.draw(g, "bot", 6, y + 6, 20, Theme.mix(Theme.VIOLET, Color.WHITE, .55));
            }
            g.setFont(Theme.font(Font.PLAIN, 13f));
            g.setColor(user ? Color.WHITE : Theme.TEXT);
            FontMetrics fm = g.getFontMetrics();
            int ty = y + PADY + fm.getAscent() - 2;
            for (String l : lines) {
                g.drawString(l, x + PADX, ty);
                ty += LINE;
            }
            if (meta != null) Theme.text(g, meta, x + 4, y + bh + 14, Theme.font(Font.PLAIN, 10.5f), Theme.DIM);
            g.dispose();
        }
    }

    /** "Copilot is thinking..." with animated dots. */
    private static final class TypingRow extends JComponent {
        private int phase;
        private final Timer t = new Timer(280, e -> {
            phase = (phase + 1) % 4;
            repaint();
        });

        TypingRow() {
            t.start();
        }

        void stop() {
            t.stop();
        }

        @Override public Dimension getPreferredSize() { return new Dimension(100, 46); }
        @Override public Dimension getMaximumSize() { return new Dimension(Integer.MAX_VALUE, 46); }

        @Override protected void paintComponent(Graphics g0) {
            Graphics2D g = Theme.quality(g0);
            g.setColor(Theme.alpha(Theme.VIOLET, 50));
            g.fillOval(0, 4, 32, 32);
            Icons.draw(g, "bot", 6, 10, 20, Theme.mix(Theme.VIOLET, Color.WHITE, .55));
            g.setColor(new Color(0x16244A));
            g.fillRoundRect(40, 4, 78, 32, 16, 16);
            for (int i = 0; i < 3; i++) {
                g.setColor(i < phase ? Theme.CYAN : Theme.DIM);
                g.fillOval(56 + i * 16, 16, 8, 8);
            }
            g.dispose();
        }
    }
}
