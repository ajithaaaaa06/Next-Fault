package com.nextfault.copilot.sim;

import com.nextfault.copilot.Config;
import com.nextfault.copilot.db.Database;
import com.nextfault.copilot.model.Link;
import com.nextfault.copilot.model.TelemetryPoint;

import java.sql.Connection;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/**
 * Java MPLS telemetry simulator. Every tick it generates bandwidth / latency / packet-loss / jitter
 * for every link and stores them in MySQL. Faults develop realistically:
 * normal -> early-warning precursor -> fault -> recovery (this is what the AI learns to predict).
 */
public final class TelemetrySimulator implements Runnable {
    public static final String[] FAULT_TYPES = {"congestion", "loss_burst", "route_flap"};

    private final Config cfg;
    private final Database db;
    private final Random rnd = new Random();
    private final List<LinkSim> sims = new ArrayList<>();
    private final ConcurrentHashMap<String, String> pendingFaults = new ConcurrentHashMap<>();
    private final AtomicBoolean autoFaults;
    private volatile boolean running = true;
    private volatile LocalDateTime simTime;
    private volatile String status = "starting";
    private Consumer<String> onStatus = s -> { };

    public TelemetrySimulator(Config cfg, Database db) {
        this.cfg = cfg;
        this.db = db;
        this.autoFaults = new AtomicBoolean(cfg.autoFaults);
        for (Link l : Link.ALL) sims.add(new LinkSim(l, rnd, cfg.faultRate));
    }

    public void onStatus(Consumer<String> c) {
        this.onStatus = c;
    }

    public String status() {
        return status;
    }

    public LocalDateTime simTime() {
        return simTime;
    }

    public void setAutoFaults(boolean on) {
        autoFaults.set(on);
    }

    public boolean autoFaults() {
        return autoFaults.get();
    }

    public void injectFault(String linkId, String type) {
        pendingFaults.put(linkId, type);
    }

    public void stop() {
        running = false;
    }

    private void setStatus(String s) {
        status = s;
        onStatus.accept(s);
    }

    @Override
    public void run() {
        Connection conn = null;
        while (running) {
            try {
                if (conn == null || conn.isClosed()) {
                    conn = db.open();
                    LocalDateTime max = db.maxTimestamp(conn);
                    if (max == null) {
                        // brand-new database: instant 2-hour warm-up so charts are not empty
                        LocalDateTime now = LocalDateTime.now().truncatedTo(ChronoUnit.MINUTES);
                        LocalDateTime t = now.minusMinutes(120);
                        for (LinkSim s : sims) s.setAutoFaults(false);
                        while (!t.isAfter(now)) {
                            db.insertBatch(conn, tick(t));
                            t = t.plusMinutes(1);
                        }
                        for (LinkSim s : sims) s.setAutoFaults(true);
                        simTime = now;
                    } else {
                        simTime = max;
                    }
                    setStatus("connected");
                }
                simTime = simTime.plusMinutes(cfg.minutesPerTick);
                for (var e : pendingFaults.entrySet()) {
                    for (LinkSim s : sims) if (s.link.id().equals(e.getKey())) s.forceFault(e.getValue());
                }
                pendingFaults.clear();
                for (LinkSim s : sims) s.setAutoFaults(autoFaults.get());
                db.insertBatch(conn, tick(simTime));
                Thread.sleep((long) (cfg.tickSeconds * 1000));
            } catch (InterruptedException ie) {
                return;
            } catch (Exception ex) {
                setStatus("error: " + ex.getMessage());
                try {
                    if (conn != null) conn.close();
                } catch (Exception ignored) { }
                conn = null;
                try {
                    Thread.sleep(4000);
                } catch (InterruptedException ie) {
                    return;
                }
            }
        }
    }

    private List<TelemetryPoint> tick(LocalDateTime t) {
        int minuteOfDay = t.getHour() * 60 + t.getMinute();
        List<TelemetryPoint> out = new ArrayList<>(sims.size());
        for (LinkSim s : sims) {
            double[] m = s.step(minuteOfDay);
            out.add(new TelemetryPoint(s.link.id(), t, m[0], m[1], m[2], m[3]));
        }
        return out;
    }

    /** Per-link state machine: ok -> precursor -> fault -> recovery -> ok. */
    static final class LinkSim {
        final Link link;
        final Random r;
        final double rate;
        boolean auto = true;
        String phase = "ok", ftype = "congestion";
        int t, pre = 1, fault = 1, rec = 1;
        double s, sPeak;

        LinkSim(Link link, Random r, double rate) {
            this.link = link;
            this.r = r;
            this.rate = rate;
        }

        void setAutoFaults(boolean b) {
            auto = b;
        }

        void forceFault(String type) {
            ftype = type;
            phase = "precursor";
            t = 0;
            pre = r.nextInt(12, 17);
            fault = r.nextInt(10, 16);
            rec = r.nextInt(6, 11);
        }

        private void advance() {
            switch (phase) {
                case "ok" -> {
                    if (auto && r.nextDouble() < link.faultProneness() * rate) {
                        ftype = FAULT_TYPES[r.nextInt(0, 3)];
                        phase = "precursor";
                        t = 0;
                        pre = r.nextInt(12, 26);
                        fault = r.nextInt(6, 15);
                        rec = r.nextInt(5, 11);
                    }
                    s = 0;
                }
                case "precursor" -> {
                    s = 0.55 * ((double) t / pre);
                    t++;
                    if (t >= pre) {
                        phase = "fault";
                        t = 0;
                    }
                }
                case "fault" -> {
                    double ramp = Math.min(1.0, t / Math.max(1.0, fault * 0.4));
                    s = 0.55 + 0.45 * ramp;
                    sPeak = s;
                    t++;
                    if (t >= fault) {
                        phase = "recovery";
                        t = 0;
                    }
                }
                default -> {
                    s = sPeak * (1 - (double) t / rec);
                    t++;
                    if (t >= rec) {
                        phase = "ok";
                        t = 0;
                        s = 0;
                    }
                }
            }
        }

        double[] step(int minuteOfDay) {
            advance();
            double sv = Math.max(0, s);
            double diurnal = 1 + 0.18 * Math.sin(2 * Math.PI * (minuteOfDay / 1440.0 - 0.375));
            double util = link.baseUtil() * diurnal + r.nextGaussian() * 0.025;
            double loss = 0.04 + (-Math.log(1 - r.nextDouble()) * 0.03);
            double jitter = 1.1 + r.nextGaussian() * 0.25;
            double latMult;
            switch (ftype) {
                case "congestion" -> {
                    util += 0.50 * sv;
                    latMult = 1 + 0.4 * sv + 6 * Math.pow(sv, 3);
                    loss += 6.5 * sv * sv;
                    jitter += 7 * sv;
                }
                case "loss_burst" -> {
                    util += 0.05 * sv;
                    latMult = 1 + 0.3 * sv + 1.5 * Math.pow(sv, 3);
                    loss += 9 * sv * sv;
                    jitter += 3 * sv;
                }
                default -> {
                    util += 0.10 * sv;
                    latMult = 1 + 0.8 * sv + 8 * Math.pow(sv, 3);
                    loss += 3.5 * sv * sv;
                    jitter += 9 * sv;
                }
            }
            if (r.nextDouble() < 0.002) latMult += 0.6;
            util = Math.min(0.99, Math.max(0.02, util));
            double latency = link.baseLatencyMs() * latMult * (1 + r.nextGaussian() * 0.05);
            return new double[]{round(util * link.capacityMbps(), 2), round(Math.max(1.0, latency), 2),
                    round(Math.max(0, loss), 3), round(Math.max(0.2, jitter), 2)};
        }

        private static double round(double v, int d) {
            double f = Math.pow(10, d);
            return Math.round(v * f) / f;
        }
    }
}
