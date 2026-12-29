package com.nextfault.copilot.ui;

import com.nextfault.copilot.Config;

import javax.swing.*;
import java.awt.*;

/** Read-only runtime configuration summary; secrets are intentionally never displayed. */
public final class SettingsPanel extends JPanel {
    public SettingsPanel(Config cfg) {
        super(new BorderLayout(0, 14));
        setOpaque(false);
        JPanel grid = new JPanel(new GridLayout(2, 2, 16, 14));
        grid.setOpaque(false);
        grid.add(item("Telemetry source", cfg.telemetrySource.toUpperCase(),
                "Change telemetry.source in the shared project config."));
        grid.add(item("AI service", cfg.aiHost + ":" + cfg.aiPort,
                "Local Flask API used for status, predictions and copilot answers."));
        grid.add(item("Database", cfg.dbHost + ":" + cfg.dbPort + "  ·  " + cfg.dbName,
                "MySQL is polled directly by the Swing dashboard."));
        grid.add(item("Offline model", cfg.ollamaModel,
                "Ollama inference is local when the model is installed."));
        add(grid, BorderLayout.CENTER);

        JLabel note = new JLabel("Configuration file  ·  " + (cfg.file == null ? "config.properties not found" : cfg.file));
        note.setFont(Theme.font(Font.PLAIN, 11.5f));
        note.setForeground(Theme.DIM);
        add(note, BorderLayout.SOUTH);
    }

    private static JComponent item(String label, String value, String detail) {
        JPanel panel = new JPanel(new BorderLayout(0, 5));
        panel.setOpaque(false);
        JLabel name = new JLabel(label.toUpperCase());
        name.setFont(Theme.font(Font.BOLD, 10.5f));
        name.setForeground(Theme.DIM);
        JLabel current = new JLabel(value);
        current.setFont(Theme.font(Font.BOLD, 13f));
        current.setForeground(Theme.TEXT);
        JLabel hint = new JLabel("<html>" + detail + "</html>");
        hint.setFont(Theme.font(Font.PLAIN, 11f));
        hint.setForeground(Theme.MUTED);
        panel.add(name, BorderLayout.NORTH);
        panel.add(current, BorderLayout.CENTER);
        panel.add(hint, BorderLayout.SOUTH);
        return panel;
    }
}
