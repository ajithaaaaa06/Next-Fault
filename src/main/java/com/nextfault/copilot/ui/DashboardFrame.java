package com.nextfault.copilot.ui;

import com.nextfault.copilot.Config;
import com.nextfault.copilot.db.Database;
import com.nextfault.copilot.model.*;
import com.nextfault.copilot.net.AiClient;
import com.nextfault.copilot.sim.TelemetrySimulator;

import javax.imageio.ImageIO;
import javax.swing.*;
import java.awt.*;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.URL;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/** NEXT FAULT operations workspace; existing MySQL, simulator and Flask integrations remain the source of truth. */
public class DashboardFrame extends JFrame {
    private final Config cfg;
    private final Database db;
    private final AiClient ai;
    private final TelemetrySimulator sim;
    private final ScheduledExecutorService pool = Executors.newScheduledThreadPool(3, r -> {
        Thread t = new Thread(r, "dashboard-poller");
        t.setDaemon(true);
        return t;
    });

    private final LinkListPanel linkList = new LinkListPanel(this::selectLink);
    private final NavigationPanel navigation = new NavigationPanel(this::navigate);
    private final KpiCard kHealthy = new KpiCard("Healthy MPLS links", "network", Theme.GREEN);
    private final KpiCard kAnoms = new KpiCard("Active anomalies", "alert", Theme.AMBER);
    private final KpiCard kRisk = new KpiCard("Peak fault probability", "risk", Theme.RED);
    private final KpiCard kLat = new KpiCard("Average latency", "pulse", Theme.BLUE);
    private final KpiCard kBandwidth = new KpiCard("Bandwidth utilization", "chart", Theme.CYAN);
    private final KpiCard kLoss = new KpiCard("Average packet loss", "activity", Theme.VIOLET);
    private final TelemetryPanel telemetry = new TelemetryPanel();
    private final TopologyPanel topology = new TopologyPanel(this::selectLink);
    private final PredictionPanel predictions = new PredictionPanel();
    private final AlertsPanel alerts = new AlertsPanel(this::selectLink);
    private final AlertsPanel historyPanel = new AlertsPanel(this::selectLink);
    private final LinkListPanel linkDirectory = new LinkListPanel(this::selectLink);
    private final CopilotPanel copilot;
    private final SettingsPanel settings;
    private final Widgets.Pill airPill = new Widgets.Pill("AIR-GAP CHECK", Theme.DIM, true);
    private final Widgets.Pill enginePill = new Widgets.Pill("AI ENGINE  ...", Theme.DIM, true);
    private final Widgets.Pill llmPill = new Widgets.Pill("LLM  ...", Theme.DIM, true);
    private final Widgets.Pill dbPill = new Widgets.Pill("MYSQL  ...", Theme.DIM, true);
    private final JLabel simClock = new JLabel("Waiting for telemetry");
    private final JLabel telemetryCaption = new JLabel();
    private final JLabel engineNote = new JLabel();
    private final JLabel modelLine = new JLabel();

    private final CardLayout pageLayout = new CardLayout();
    private JPanel pageDeck;
    private volatile String selected = "LK-101";
    private volatile LocalDateTime lastTs;
    private volatile List<LinkStatus> latestLinks = List.of();

    public DashboardFrame(Config cfg, Database db, TelemetrySimulator sim) {
        super("NEXT FAULT  ·  Air-Gapped Predictive Copilot for Secure MPLS Operations");
        this.cfg = cfg;
        this.db = db;
        this.sim = sim;
        this.ai = new AiClient(cfg);
        this.copilot = new CopilotPanel((q, linkId) -> ai.ask(q, linkId, 200));
        this.settings = new SettingsPanel(cfg);

        setDefaultCloseOperation(EXIT_ON_CLOSE);
        getContentPane().setBackground(Theme.BG);
        setLayout(new BorderLayout());
        add(buildSidebar(), BorderLayout.WEST);
        add(buildWorkspace(), BorderLayout.CENTER);

        Dimension screen = Toolkit.getDefaultToolkit().getScreenSize();
        setMinimumSize(new Dimension(1100, 680));
        setSize(Math.max(1100, Math.min(1580, screen.width - 36)),
                Math.max(680, Math.min(980, screen.height - 70)));
        setLocationRelativeTo(null);

        selectLink("LK-101");
        startPolling();
    }

    private JComponent buildSidebar() {
        JPanel sidebar = new JPanel(new BorderLayout(0, 0));
        sidebar.setBackground(Theme.SIDEBAR);
        sidebar.setBorder(BorderFactory.createMatteBorder(0, 0, 0, 1, Theme.BORDER));
        sidebar.setPreferredSize(new Dimension(246, 100));
        sidebar.add(buildBrand(), BorderLayout.NORTH);

        JPanel body = new JPanel();
        body.setOpaque(false);
        body.setLayout(new BoxLayout(body, BoxLayout.Y_AXIS));
        body.setBorder(BorderFactory.createEmptyBorder(8, 13, 12, 13));
        body.add(sectionLabel("WORKSPACE"));
        body.add(Box.createVerticalStrut(7));
        body.add(navigation);
        body.add(Box.createVerticalStrut(7));
        body.add(sectionLabel("MPLS LINKS"));
        body.add(Box.createVerticalStrut(6));
        linkList.setPreferredSize(new Dimension(214, Link.ALL.size() * 52));
        linkList.setMaximumSize(new Dimension(Integer.MAX_VALUE, Link.ALL.size() * 52));
        body.add(linkList);
        JScrollPane sideScroll = Widgets.scroll(body);
        sideScroll.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        sideScroll.getVerticalScrollBar().setPreferredSize(new Dimension(7, 0));
        sidebar.add(sideScroll, BorderLayout.CENTER);
        sidebar.add(buildSidebarFooter(), BorderLayout.SOUTH);
        return sidebar;
    }

    private JComponent buildBrand() {
        JPanel brand = new JPanel(new BorderLayout(12, 0)) {
            @Override protected void paintComponent(Graphics g0) {
                super.paintComponent(g0);
                Graphics2D g = Theme.quality(g0);
                g.setColor(Theme.BORDER);
                g.drawLine(14, getHeight() - 1, getWidth() - 14, getHeight() - 1);
                g.dispose();
            }
        };
        brand.setOpaque(false);
        brand.setBorder(BorderFactory.createEmptyBorder(15, 18, 15, 16));
        JComponent mark = createBrandMark();
        brand.add(mark, BorderLayout.WEST);
        JPanel words = new JPanel();
        words.setOpaque(false);
        words.setLayout(new BoxLayout(words, BoxLayout.Y_AXIS));
        JLabel project = new JLabel("PROJECT");
        project.setFont(Theme.font(Font.BOLD, 9.5f));
        project.setForeground(Theme.DIM);
        JLabel name = new JLabel("NEXT FAULT");
        name.setFont(Theme.displayFont(Font.BOLD, 21f));
        name.setForeground(Theme.TEXT);
        JLabel detail = new JLabel("AIR-GAPPED MPLS OPS");
        detail.setFont(Theme.font(Font.BOLD, 8.5f));
        detail.setForeground(Theme.CYAN);
        words.add(project);
        words.add(name);
        words.add(detail);
        brand.add(words, BorderLayout.CENTER);
        return brand;
    }

    private JComponent createBrandMark() {
        URL resource = DashboardFrame.class.getResource("/com/nextfault/copilot/ui/next-fault-mark.png");
        if (resource == null) {
            throw new IllegalStateException("NEXT FAULT logo resource is missing");
        }
        BufferedImage logo;
        try {
            logo = ImageIO.read(resource);
        } catch (IOException e) {
            throw new IllegalStateException("NEXT FAULT logo resource could not be read", e);
        }
        if (logo == null) {
            throw new IllegalStateException("NEXT FAULT logo resource is not a supported image");
        }

        return new JComponent() {
            @Override public Dimension getPreferredSize() { return new Dimension(48, 48); }

            @Override protected void paintComponent(Graphics g0) {
                Graphics2D g = Theme.quality(g0);
                int w = getWidth();
                int h = getHeight();
                RoundRectangle2D tile = new RoundRectangle2D.Float(0.5f, 0.5f, w - 1, h - 1, 11, 11);
                g.setColor(new Color(0xF7F6F1));
                g.fill(tile);
                Shape oldClip = g.getClip();
                g.clip(tile);
                double scale = Math.min((w - 2.0) / logo.getWidth(), (h - 2.0) / logo.getHeight());
                int imageWidth = (int) Math.round(logo.getWidth() * scale);
                int imageHeight = (int) Math.round(logo.getHeight() * scale);
                int x = (w - imageWidth) / 2;
                int y = (h - imageHeight) / 2;
                g.drawImage(logo, x, y, imageWidth, imageHeight, null);
                g.setClip(oldClip);
                g.setColor(Theme.alpha(Theme.CYAN, 110));
                g.draw(tile);
                g.dispose();
            }
        };
    }

    private JComponent buildSidebarFooter() {
        JPanel footer = new JPanel();
        footer.setOpaque(false);
        footer.setLayout(new BoxLayout(footer, BoxLayout.Y_AXIS));
        footer.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, Theme.BORDER),
                BorderFactory.createEmptyBorder(10, 15, 12, 13)));

        String simulatorMode = "simulator".equals(cfg.telemetrySource) ? "SIMULATOR" : "CONTAINERLAB · LIVE";
        JLabel source = new JLabel("DATA SOURCE  ·  " + simulatorMode);
        source.setFont(Theme.font(Font.BOLD, 9.5f));
        source.setForeground("simulator".equals(cfg.telemetrySource) ? Theme.BLUE : Theme.CYAN);
        source.setAlignmentX(Component.LEFT_ALIGNMENT);
        footer.add(source);

        if ("simulator".equals(cfg.telemetrySource)) {
            footer.add(Box.createVerticalStrut(8));
            Widgets.RoundButton inject = new Widgets.RoundButton("Inject link fault", "bolt", false).accent(Theme.AMBER);
            inject.setAlignmentX(Component.LEFT_ALIGNMENT);
            inject.setMaximumSize(new Dimension(Integer.MAX_VALUE, 32));
            inject.addActionListener(e -> {
                JPopupMenu menu = new JPopupMenu();
                String[][] options = {
                        {"Congestion", "congestion"},
                        {"Packet-loss burst", "loss_burst"},
                        {"Route flap", "route_flap"}};
                for (String[] option : options) {
                    JMenuItem item = new JMenuItem(option[0]);
                    item.addActionListener(event -> sim.injectFault(selected, option[1]));
                    menu.add(item);
                }
                menu.show(inject, 0, inject.getHeight() + 3);
            });
            footer.add(inject);
            JCheckBox auto = new JCheckBox("Automatic fault scenarios", sim.autoFaults());
            auto.setOpaque(false);
            auto.setForeground(Theme.MUTED);
            auto.setFont(Theme.font(Font.PLAIN, 10.5f));
            auto.setFocusPainted(false);
            auto.setAlignmentX(Component.LEFT_ALIGNMENT);
            auto.addActionListener(e -> sim.setAutoFaults(auto.isSelected()));
            footer.add(auto);
        } else {
            JLabel liveNote = new JLabel("<html>SR Linux counters and active<br>link probes are polled locally.</html>");
            liveNote.setFont(Theme.font(Font.PLAIN, 10.5f));
            liveNote.setForeground(Theme.DIM);
            liveNote.setAlignmentX(Component.LEFT_ALIGNMENT);
            liveNote.setBorder(BorderFactory.createEmptyBorder(5, 0, 3, 0));
            footer.add(liveNote);
        }

        modelLine.setFont(Theme.font(Font.PLAIN, 10f));
        modelLine.setForeground(Theme.DIM);
        modelLine.setAlignmentX(Component.LEFT_ALIGNMENT);
        modelLine.setText("<html>Isolation Forest<br>Local forecaster · Ollama</html>");
        footer.add(modelLine);
        engineNote.setFont(Theme.font(Font.PLAIN, 10.5f));
        engineNote.setForeground(Theme.AMBER);
        engineNote.setAlignmentX(Component.LEFT_ALIGNMENT);
        footer.add(engineNote);
        return footer;
    }

    private JComponent buildWorkspace() {
        JPanel workspace = new JPanel(new BorderLayout());
        workspace.setBackground(Theme.BG);
        workspace.add(buildHeader(), BorderLayout.NORTH);
        workspace.add(buildContent(), BorderLayout.CENTER);
        return workspace;
    }

    private JComponent buildHeader() {
        JPanel header = new JPanel(new BorderLayout(18, 0));
        header.setBackground(Theme.BG);
        header.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, Theme.BORDER),
                BorderFactory.createEmptyBorder(13, 22, 12, 20)));

        JPanel titleBlock = new JPanel();
        titleBlock.setOpaque(false);
        titleBlock.setLayout(new BoxLayout(titleBlock, BoxLayout.Y_AXIS));
        JLabel project = new JLabel("NEXT FAULT");
        project.setFont(Theme.font(Font.BOLD, 10.5f));
        project.setForeground(Theme.CYAN);
        JLabel title = new JLabel("Air-Gapped Predictive Copilot for Secure MPLS Operations");
        title.setFont(Theme.font(Font.BOLD, 17f));
        title.setForeground(Theme.TEXT);
        simClock.setFont(Theme.font(Font.PLAIN, 11f));
        simClock.setForeground(Theme.MUTED);
        titleBlock.add(project);
        titleBlock.add(Box.createVerticalStrut(2));
        titleBlock.add(title);
        titleBlock.add(Box.createVerticalStrut(3));
        titleBlock.add(simClock);
        header.add(titleBlock, BorderLayout.WEST);

        JPanel status = new JPanel(new GridLayout(2, 2, 7, 5));
        status.setOpaque(false);
        status.add(enginePill);
        status.add(dbPill);
        status.add(llmPill);
        status.add(airPill);
        header.add(status, BorderLayout.EAST);
        return header;
    }

    private JComponent buildContent() {
        pageDeck = new JPanel(pageLayout);
        pageDeck.setOpaque(false);

        JPanel kpis = new JPanel(new GridLayout(2, 3, 10, 10));
        kpis.setOpaque(false);
        kpis.setPreferredSize(new Dimension(1000, 218));
        kpis.setMaximumSize(new Dimension(Integer.MAX_VALUE, 218));
        kpis.add(kHealthy);
        kpis.add(kAnoms);
        kpis.add(kRisk);
        kpis.add(kLat);
        kpis.add(kBandwidth);
        kpis.add(kLoss);
        addPage("overview", "Network overview",
                "Live service health and a concise view of the MPLS network.", kpis);

        Card topologyCard = new Card("Network topology", "topology", Theme.CYAN);
        topologyCard.setHeaderRight(sourceTag());
        topologyCard.setContent(topology);
        topology.setPreferredSize(new Dimension(1000, 390));
        sizeSection(topologyCard, 460);
        addPage("topology", "Network topology",
                "Router adjacency, link health, latency and packet loss.", topologyCard);

        Card telemetryCard = new Card("Live telemetry", "activity", Theme.CYAN);
        telemetryCaption.setFont(Theme.font(Font.PLAIN, 10.5f));
        telemetryCaption.setForeground(Theme.MUTED);
        telemetryCard.setHeaderRight(telemetryCaption);
        telemetry.setPreferredSize(new Dimension(1000, 430));
        telemetryCard.setContent(telemetry);
        sizeSection(telemetryCard, 500);
        addPage("telemetry", "Live telemetry",
                "Bandwidth, latency, packet loss and jitter for the selected MPLS link.", telemetryCard);

        Card predictionCard = new Card("Predictive analytics", "risk", Theme.VIOLET);
        predictionCard.setHeaderRight(new JLabel("15 / 30 MIN"));
        predictions.setPreferredSize(new Dimension(1000, 430));
        predictionCard.setContent(predictions);
        sizeSection(predictionCard, 500);
        addPage("predictions", "Predictive analytics",
                "Fault probability, risk outlook and recommended next actions.", predictionCard);

        Card linksCard = new Card("MPLS link directory", "link", Theme.BLUE);
        linksCard.setContent(linkDirectory);
        sizeSection(linksCard, 410);
        addPage("links", "MPLS links",
                "Select a link to update its telemetry, forecasts and copilot context.", linksCard);

        Card alertsCard = new Card("Anomaly alerts", "alert", Theme.AMBER);
        JLabel alertCaption = new JLabel("ISOLATION FOREST  ·  LAST 12 HOURS");
        alertCaption.setFont(Theme.font(Font.BOLD, 9.5f));
        alertCaption.setForeground(Theme.DIM);
        alertsCard.setHeaderRight(alertCaption);
        alertsCard.setContent(alerts);
        sizeSection(alertsCard, 470);
        addPage("alerts", "Anomaly alerts",
                "Active detections and recent model findings.", alertsCard);

        Card historyCard = new Card("Incident history", "history", Theme.BLUE);
        historyCard.setHeaderRight(new JLabel("LAST 12 HOURS"));
        historyCard.setContent(historyPanel);
        sizeSection(historyCard, 470);
        addPage("history", "Incident history",
                "Resolved and active incidents across the monitored links.", historyCard);

        Card copilotCard = new Card("AI operations copilot", "bot", Theme.VIOLET);
        JLabel copilotCaption = new JLabel("LOCAL INFERENCE  ·  NETWORK-AWARE");
        copilotCaption.setFont(Theme.font(Font.BOLD, 9.5f));
        copilotCaption.setForeground(Theme.DIM);
        copilotCard.setHeaderRight(copilotCaption);
        copilot.setPreferredSize(new Dimension(1000, 430));
        copilotCard.setContent(copilot);
        sizeSection(copilotCard, 500);
        addPage("copilot", "AI operations copilot",
                "Ask questions with current network and selected-link context.", copilotCard);

        Card settingsCard = new Card("System settings & runtime", "settings", Theme.BLUE);
        settingsCard.setContent(settings);
        sizeSection(settingsCard, 300);
        addPage("settings", "System settings",
                "Runtime endpoints, data source and local model configuration.", settingsCard);

        pageLayout.show(pageDeck, "overview");
        return pageDeck;
    }

    private void addPage(String id, String title, String subtitle, JComponent section) {
        JPanel content = new JPanel();
        content.setOpaque(false);
        content.setLayout(new BoxLayout(content, BoxLayout.Y_AXIS));
        content.setBorder(BorderFactory.createEmptyBorder(19, 20, 24, 22));

        JPanel titleBlock = new JPanel();
        titleBlock.setOpaque(false);
        titleBlock.setLayout(new BoxLayout(titleBlock, BoxLayout.Y_AXIS));
        JLabel eyebrow = new JLabel("OPERATIONS CENTER  /  " + title.toUpperCase(Locale.ROOT));
        eyebrow.setFont(Theme.font(Font.BOLD, 9.5f));
        eyebrow.setForeground(Theme.DIM);
        JLabel heading = new JLabel(title);
        heading.setFont(Theme.displayFont(Font.BOLD, 27f));
        heading.setForeground(Theme.TEXT);
        JLabel description = new JLabel(subtitle);
        description.setFont(Theme.font(Font.PLAIN, 12.5f));
        description.setForeground(Theme.MUTED);
        titleBlock.add(eyebrow);
        titleBlock.add(Box.createVerticalStrut(3));
        titleBlock.add(heading);
        titleBlock.add(Box.createVerticalStrut(3));
        titleBlock.add(description);
        titleBlock.setAlignmentX(Component.LEFT_ALIGNMENT);

        section.setAlignmentX(Component.LEFT_ALIGNMENT);
        content.add(titleBlock);
        content.add(Box.createVerticalStrut(16));
        content.add(section);

        JScrollPane page = Widgets.scroll(content);
        page.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        page.getVerticalScrollBar().setPreferredSize(new Dimension(10, 0));
        pageDeck.add(page, id);
    }

    private JComponent sourceTag() {
        String text = "simulator".equals(cfg.telemetrySource) ? "SIMULATED LINK MAP" : "CONTAINERLAB · L3 RING";
        JLabel label = new JLabel(text);
        label.setFont(Theme.font(Font.BOLD, 9.5f));
        label.setForeground(Theme.CYAN);
        return label;
    }

    private static void sizeSection(JComponent component, int height) {
        component.setAlignmentX(Component.LEFT_ALIGNMENT);
        component.setPreferredSize(new Dimension(1000, height));
        component.setMaximumSize(new Dimension(Integer.MAX_VALUE, height));
    }

    private JLabel sectionLabel(String text) {
        JLabel label = new JLabel(text);
        label.setFont(Theme.font(Font.BOLD, 9.5f));
        label.setForeground(Theme.DIM);
        label.setAlignmentX(Component.LEFT_ALIGNMENT);
        return label;
    }

    private void navigate(String section) {
        navigation.setActive(section);
        if ("alerts".equals(section)) alerts.showActiveOnly();
        if ("history".equals(section)) historyPanel.showAll();
        pageLayout.show(pageDeck, section);
    }

    private void selectLink(String id) {
        if (id == null || Link.byId(id) == null) return;
        selected = id;
        Link link = Link.byId(id);
        linkList.select(id);
        linkDirectory.select(id);
        topology.setData(latestLinks, id);
        telemetryCaption.setText(id + "  ·  " + link.shortName());
        lastTs = null;
        LinkStatus status = selectedStatus();
        predictions.setStatus(status);
        copilot.setContext(status, id);
        telemetry.clear();
        predictions.setHistory(new double[0]);
        pool.execute(this::pollTelemetry);
        pool.execute(this::pollRisk);
    }

    private LinkStatus selectedStatus() {
        for (LinkStatus status : latestLinks) if (status.linkId().equals(selected)) return status;
        return null;
    }

    private void startPolling() {
        pool.scheduleWithFixedDelay(this::pollStatus, 300, 2000, TimeUnit.MILLISECONDS);
        pool.scheduleWithFixedDelay(this::pollTelemetry, 500, 2000, TimeUnit.MILLISECONDS);
        pool.scheduleWithFixedDelay(this::pollIncidents, 1500, 4000, TimeUnit.MILLISECONDS);
        pool.scheduleWithFixedDelay(this::pollRisk, 2000, 4000, TimeUnit.MILLISECONDS);
        pool.scheduleWithFixedDelay(this::pollHealth, 400, 5000, TimeUnit.MILLISECONDS);
        pool.scheduleWithFixedDelay(this::pollAirGap, 600, 15000, TimeUnit.MILLISECONDS);
    }

    private void pollStatus() {
        try {
            Snapshot snapshot = ai.status();
            latestLinks = List.copyOf(snapshot.links());
            SwingUtilities.invokeLater(() -> {
                linkList.update(snapshot.links());
                linkDirectory.update(snapshot.links());
                topology.setData(snapshot.links(), selected);
                simClock.setText((isLive() ? "LIVE TELEMETRY" : "SIMULATION")
                        + "  ·  latest sample  " + (snapshot.simTime() == null ? "--" : snapshot.simTime()));
                if (snapshot.links().isEmpty()) return;

                double capacity = snapshot.links().stream().mapToDouble(LinkStatus::capacity).sum();
                double bandwidth = snapshot.links().stream().mapToDouble(LinkStatus::bandwidth).sum();
                double loss = snapshot.links().stream().mapToDouble(LinkStatus::loss).average().orElse(0);
                kHealthy.set(snapshot.healthy() + " / " + snapshot.total(),
                        snapshot.healthy() == snapshot.total() ? "all links nominal" : (snapshot.total() - snapshot.healthy()) + " need attention",
                        snapshot.healthy() == snapshot.total() ? Theme.GREEN : Theme.AMBER);
                kAnoms.set(String.valueOf(snapshot.activeAnomalies()),
                        snapshot.activeAnomalies() == 0 ? "no active incidents" : "active model detections",
                        snapshot.activeAnomalies() == 0 ? Theme.TEXT : Theme.RED);
                boolean forecastAvailable = snapshot.links().stream().anyMatch(LinkStatus::forecastAvailable);
                kRisk.set(forecastAvailable
                                ? String.format(Locale.ROOT, "%.0f%%", snapshot.maxRisk() * 100) : "—",
                        forecastAvailable ? "15-minute outlook  ·  " + snapshot.maxRiskLink()
                                : "awaiting real fault examples",
                        forecastAvailable ? Theme.riskColor(snapshot.maxRisk()) : Theme.DIM);
                kLat.set(String.format(Locale.ROOT, "%.1f ms", snapshot.avgLatency()),
                        "network-wide mean", snapshot.avgLatency() >= 80 ? Theme.RED
                                : snapshot.avgLatency() >= 45 ? Theme.AMBER : Theme.TEXT);
                kBandwidth.set(String.format(Locale.ROOT, "%.1f%%", capacity <= 0 ? 0 : bandwidth * 100 / capacity),
                        String.format(Locale.ROOT, "%.2f Mbps aggregate", bandwidth), Theme.TEXT);
                kLoss.set(String.format(Locale.ROOT, "%.2f%%", loss),
                        "mean across " + snapshot.total() + " links",
                        loss >= 2.5 ? Theme.RED : loss >= 1 ? Theme.AMBER : Theme.TEXT);

                LinkStatus status = selectedStatus();
                predictions.setStatus(status);
                copilot.setContext(status);
            });
        } catch (Exception e) {
            SwingUtilities.invokeLater(() -> {
                enginePill.set("AI ENGINE  offline", Theme.RED);
                engineNote.setText("<html>Status API unavailable: " + escape(e.getMessage()) + "</html>");
            });
        }
    }

    private void pollTelemetry() {
        String id = selected;
        try {
            List<TelemetryPoint> points = lastTs == null ? db.recent(id, 90) : db.since(id, lastTs);
            if (!id.equals(selected)) return;
            if (points.isEmpty()) {
                SwingUtilities.invokeLater(() -> {
                    dbPill.set("MYSQL  connected", Theme.GREEN);
                    if (lastTs == null) telemetry.setEmptyMessage("Waiting for telemetry samples");
                });
                return;
            }
            lastTs = points.get(points.size() - 1).ts();
            SwingUtilities.invokeLater(() -> {
                if (id.equals(selected)) telemetry.add(points);
                dbPill.set("MYSQL  connected", Theme.GREEN);
            });
        } catch (Exception e) {
            SwingUtilities.invokeLater(() -> {
                dbPill.set("MYSQL  offline", Theme.RED);
                telemetry.setUnavailable("MySQL telemetry unavailable");
            });
        }
    }

    private void pollIncidents() {
        try {
            List<Incident> incidents = ai.incidents(720, 40);
            SwingUtilities.invokeLater(() -> {
                alerts.setIncidents(incidents);
                historyPanel.setIncidents(incidents);
            });
        } catch (Exception e) {
            SwingUtilities.invokeLater(() -> {
                alerts.setLoadError("Incident feed unavailable");
                historyPanel.setLoadError("Incident feed unavailable");
            });
        }
    }

    private void pollRisk() {
        String id = selected;
        try {
            double[] history = ai.riskHistory(id, 90);
            SwingUtilities.invokeLater(() -> {
                if (id.equals(selected)) predictions.setHistory(history);
            });
        } catch (Exception e) {
            SwingUtilities.invokeLater(predictions::setHistoryUnavailable);
        }
    }

    private void pollHealth() {
        try {
            Health health = ai.health();
            SwingUtilities.invokeLater(() -> {
                if (health.ready()) {
                    enginePill.set("AI ENGINE  online", Theme.GREEN);
                    engineNote.setText("");
                } else {
                    Color statusColor = "error".equals(health.phase()) ? Theme.RED : Theme.AMBER;
                    enginePill.set("AI ENGINE  " + health.phase().replace('_', ' '), statusColor);
                    engineNote.setForeground(statusColor);
                    engineNote.setText("<html>" + escape(health.message()) + "</html>");
                }
                if (health.llmReady()) llmPill.set("LLM  " + health.llmModel(), Theme.GREEN);
                else if (health.llmRunning()) llmPill.set("LLM  model missing", Theme.AMBER);
                else llmPill.set("LLM  rules fallback", Theme.AMBER);
                modelLine.setText("<html>Isolation Forest<br>" + escape(health.forecaster())
                        + "<br>" + (health.llmReady() ? "Local " + escape(health.llmModel()) : "Rules copilot") + "</html>");
            });
        } catch (Exception e) {
            SwingUtilities.invokeLater(() -> {
                enginePill.set("AI ENGINE  offline", Theme.RED);
                llmPill.set("LLM  unavailable", Theme.AMBER);
                engineNote.setForeground(Theme.RED);
                engineNote.setText("<html>Health endpoint unavailable</html>");
            });
        }
    }

    private void pollAirGap() {
        boolean reachable = false;
        for (String host : new String[]{"1.1.1.1", "8.8.8.8"}) {
            try (Socket socket = new Socket()) {
                socket.connect(new InetSocketAddress(host, 53), 1200);
                reachable = true;
                break;
            } catch (Exception ignored) { }
        }
        final boolean internetReachable = reachable;
        SwingUtilities.invokeLater(() -> {
            if (internetReachable) airPill.set("INTERNET REACHABLE", Theme.AMBER);
            else airPill.set("AIR-GAPPED", Theme.GREEN);
        });
    }

    private boolean isLive() {
        return "containerlab".equals(cfg.telemetrySource);
    }

    private static String escape(String text) {
        return text == null ? "" : text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }
}
