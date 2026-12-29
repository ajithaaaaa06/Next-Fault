package com.nextfault.copilot;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Properties;

/** Reads config.properties (shared with the Python AI engine). */
public final class Config {
    public final String dbHost, dbName, dbUser, dbPassword, aiHost, ollamaModel, telemetrySource;
    public final int dbPort, aiPort, minutesPerTick;
    public final double tickSeconds, faultRate;
    public final boolean autoFaults;
    public final Path file;

    private Config(Properties p, Path file) {
        this.file = file;
        dbHost = p.getProperty("db.host", "localhost");
        dbPort = Integer.parseInt(p.getProperty("db.port", "3306"));
        dbName = p.getProperty("db.name", "mpls_copilot");
        dbUser = p.getProperty("db.user", "root");
        dbPassword = p.getProperty("db.password", "");
        aiHost = p.getProperty("ai.host", "127.0.0.1");
        aiPort = Integer.parseInt(p.getProperty("ai.port", "5000"));
        ollamaModel = p.getProperty("ollama.model", "llama3");
        telemetrySource = p.getProperty("telemetry.source", "simulator").trim().toLowerCase();
        tickSeconds = Double.parseDouble(p.getProperty("sim.tick_seconds", "2"));
        minutesPerTick = Integer.parseInt(p.getProperty("sim.minutes_per_tick", "1"));
        autoFaults = Boolean.parseBoolean(p.getProperty("sim.auto_faults", "true"));
        faultRate = Double.parseDouble(p.getProperty("sim.fault_rate", "0.6"));
    }

    public static Config load() {
        Properties p = new Properties();
        Path found = null;
        Path dir = Paths.get("").toAbsolutePath();
        for (int i = 0; i < 4 && dir != null; i++, dir = dir.getParent()) {
            Path f = dir.resolve("config.properties");
            if (Files.exists(f)) {
                found = f;
                break;
            }
        }
        try {
            if (found != null) {
                try (InputStream in = Files.newInputStream(found)) {
                    p.load(in);
                }
            }
        } catch (IOException e) {
            System.err.println("Could not read config.properties: " + e.getMessage());
        }
        return new Config(p, found);
    }
}
