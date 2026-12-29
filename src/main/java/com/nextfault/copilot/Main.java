package com.nextfault.copilot;

import com.nextfault.copilot.db.Database;
import com.nextfault.copilot.sim.TelemetrySimulator;
import com.nextfault.copilot.ui.DashboardFrame;
import com.nextfault.copilot.ui.Theme;

import javax.swing.*;

/** Entry point: connects to MySQL, starts the configured telemetry source and opens the dashboard. */
public final class Main {
    public static void main(String[] args) {
        Config cfg = Config.load();
        System.out.println("NEXT FAULT");
        System.out.println("  config : " + (cfg.file == null ? "(defaults - config.properties not found)" : cfg.file));
        System.out.println("  MySQL  : " + cfg.dbUser + "@" + cfg.dbHost + ":" + cfg.dbPort + "/" + cfg.dbName);

        Database db = new Database(cfg);
        try {
            db.init();
        } catch (Exception e) {
            String msg = "Could not connect to MySQL as '" + cfg.dbUser + "' on " + cfg.dbHost + ":" + cfg.dbPort + "\n\n"
                    + e.getMessage() + "\n\nCheck that MySQL is running and the username/password in config.properties are correct.";
            System.err.println(msg);
            Theme.installDefaults();
            JOptionPane.showMessageDialog(null, msg, "MySQL connection failed", JOptionPane.ERROR_MESSAGE);
            System.exit(1);
            return;
        }

        TelemetrySimulator sim = new TelemetrySimulator(cfg, db);
        if ("simulator".equals(cfg.telemetrySource)) {
            Thread t = new Thread(sim, "telemetry-simulator");
            t.setDaemon(true);
            t.start();
        } else if (!"containerlab".equals(cfg.telemetrySource)) {
            System.err.println("Unknown telemetry.source '" + cfg.telemetrySource
                    + "'; telemetry simulator is disabled.");
        }

        SwingUtilities.invokeLater(() -> {
            Theme.installDefaults();
            new DashboardFrame(cfg, db, sim).setVisible(true);
        });
    }
}
