package com.nextfault.copilot.db;

import com.nextfault.copilot.Config;
import com.nextfault.copilot.model.Link;
import com.nextfault.copilot.model.TelemetryPoint;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.sql.*;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/** All MySQL access (JDBC, PreparedStatements). Times are stored as simulated-clock DATETIMEs. */
public final class Database {
    public static final DateTimeFormatter SQL_TS = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private final Config cfg;

    public Database(Config cfg) {
        this.cfg = cfg;
    }

    private String url(boolean withDb) {
        return "jdbc:mysql://" + cfg.dbHost + ":" + cfg.dbPort + "/" + (withDb ? cfg.dbName : "")
                + "?useSSL=false&allowPublicKeyRetrieval=true&connectTimeout=5000&socketTimeout=20000";
    }

    public Connection open() throws SQLException {
        return DriverManager.getConnection(url(true), cfg.dbUser, cfg.dbPassword);
    }

    /** Creates the database, tables and link catalogue if they do not exist. */
    public void init() throws SQLException, IOException {
        String ddl;
        try (InputStream in = Database.class.getResourceAsStream("/schema.sql")) {
            if (in == null) throw new IOException("schema.sql not found on classpath");
            ddl = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
        ddl = ddl.replaceAll("--[^\\n]*", "").replace("mpls_copilot", cfg.dbName);
        try (Connection c = DriverManager.getConnection(url(false), cfg.dbUser, cfg.dbPassword);
             Statement st = c.createStatement()) {
            for (String s : ddl.split(";")) {
                if (!s.isBlank()) st.execute(s.trim());
            }
        }
        try (Connection c = open();
             PreparedStatement ps = c.prepareStatement(
                 "INSERT INTO links (link_id, alias, name, short_name, capacity_mbps, base_latency_ms) VALUES (?,?,?,?,?,?) "
                 + "ON DUPLICATE KEY UPDATE name=VALUES(name), short_name=VALUES(short_name), "
                 + "capacity_mbps=VALUES(capacity_mbps), base_latency_ms=VALUES(base_latency_ms)")) {
            for (Link l : Link.ALL) {
                ps.setString(1, l.id());
                ps.setString(2, l.alias());
                ps.setString(3, l.name());
                ps.setString(4, l.shortName());
                ps.setInt(5, l.capacityMbps());
                ps.setDouble(6, l.baseLatencyMs());
                ps.addBatch();
            }
            ps.executeBatch();
        }
    }

    public LocalDateTime maxTimestamp(Connection c) throws SQLException {
        try (Statement st = c.createStatement(); ResultSet rs = st.executeQuery("SELECT MAX(ts) FROM telemetry")) {
            if (rs.next() && rs.getString(1) != null) return parse(rs.getString(1));
        }
        return null;
    }

    public long countTelemetry(Connection c) throws SQLException {
        try (Statement st = c.createStatement(); ResultSet rs = st.executeQuery("SELECT COUNT(*) FROM telemetry")) {
            rs.next();
            return rs.getLong(1);
        }
    }

    public void insertBatch(Connection c, List<TelemetryPoint> pts) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "INSERT INTO telemetry (link_id, ts, bandwidth_mbps, latency_ms, packet_loss_pct, jitter_ms) VALUES (?,?,?,?,?,?)")) {
            for (TelemetryPoint p : pts) {
                ps.setString(1, p.linkId());
                ps.setString(2, p.ts().format(SQL_TS));
                ps.setDouble(3, p.bandwidthMbps());
                ps.setDouble(4, p.latencyMs());
                ps.setDouble(5, p.packetLossPct());
                ps.setDouble(6, p.jitterMs());
                ps.addBatch();
            }
            ps.executeBatch();
        }
    }

    /** Last n telemetry points of a link, oldest first. */
    public List<TelemetryPoint> recent(String linkId, int n) throws SQLException {
        List<TelemetryPoint> out = new ArrayList<>();
        try (Connection c = open();
             PreparedStatement ps = c.prepareStatement(
                 "SELECT ts, bandwidth_mbps, latency_ms, packet_loss_pct, jitter_ms FROM telemetry "
                 + "WHERE link_id=? ORDER BY ts DESC LIMIT ?")) {
            ps.setString(1, linkId);
            ps.setInt(2, n);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) out.add(map(linkId, rs));
            }
        }
        java.util.Collections.reverse(out);
        return out;
    }

    /** Points newer than ts (exclusive), oldest first. */
    public List<TelemetryPoint> since(String linkId, LocalDateTime ts) throws SQLException {
        List<TelemetryPoint> out = new ArrayList<>();
        try (Connection c = open();
             PreparedStatement ps = c.prepareStatement(
                 "SELECT ts, bandwidth_mbps, latency_ms, packet_loss_pct, jitter_ms FROM telemetry "
                 + "WHERE link_id=? AND ts>? ORDER BY ts LIMIT 500")) {
            ps.setString(1, linkId);
            ps.setString(2, ts.format(SQL_TS));
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) out.add(map(linkId, rs));
            }
        }
        return out;
    }

    private static TelemetryPoint map(String linkId, ResultSet rs) throws SQLException {
        return new TelemetryPoint(linkId, parse(rs.getString(1)), rs.getDouble(2), rs.getDouble(3),
                rs.getDouble(4), rs.getDouble(5));
    }

    static LocalDateTime parse(String s) {
        return LocalDateTime.parse(s.replace(' ', 'T'));
    }
}
