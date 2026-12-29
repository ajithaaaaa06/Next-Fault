package com.nextfault.copilot.ui;

import java.awt.*;
import java.awt.geom.*;

/** Small vector icons so we do not depend on any font glyphs or image files. */
public final class Icons {
    private Icons() { }

    public static void draw(Graphics2D g0, String kind, double x, double y, double s, Color c) {
        Graphics2D g = (Graphics2D) g0.create();
        g.translate(x, y);
        g.scale(s / 24.0, s / 24.0);
        g.setColor(c);
        g.setStroke(new BasicStroke(2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        switch (kind) {
            case "dashboard" -> {
                g.drawRoundRect(3, 3, 8, 8, 2, 2);
                g.drawRoundRect(13, 3, 8, 8, 2, 2);
                g.drawRoundRect(3, 13, 8, 8, 2, 2);
                g.drawRoundRect(13, 13, 8, 8, 2, 2);
            }
            case "link" -> {
                g.drawRoundRect(2, 6, 12, 12, 5, 5);
                g.drawRoundRect(9, 6, 12, 12, 5, 5);
                g.draw(new Line2D.Double(8, 12, 16, 12));
            }
            case "topology" -> {
                g.draw(new Line2D.Double(12, 4, 5, 12));
                g.draw(new Line2D.Double(12, 4, 19, 12));
                g.draw(new Line2D.Double(5, 12, 8, 20));
                g.draw(new Line2D.Double(19, 12, 16, 20));
                g.draw(new Line2D.Double(8, 20, 16, 20));
                for (double[] p : new double[][]{{12, 4}, {5, 12}, {19, 12}, {8, 20}, {16, 20}}) {
                    g.fill(new Ellipse2D.Double(p[0] - 2, p[1] - 2, 4, 4));
                }
            }
            case "activity" -> {
                Path2D p = new Path2D.Double();
                p.moveTo(2, 13); p.lineTo(7, 13); p.lineTo(9.3, 7); p.lineTo(13, 18);
                p.lineTo(15.7, 11); p.lineTo(18, 13); p.lineTo(22, 13);
                g.draw(p);
            }
            case "network" -> {
                g.draw(new Line2D.Double(12, 7, 5.5, 17));
                g.draw(new Line2D.Double(12, 7, 18.5, 17));
                g.draw(new Line2D.Double(5.5, 17, 18.5, 17));
                for (double[] p : new double[][]{{12, 6}, {5, 18}, {19, 18}}) g.fill(new Ellipse2D.Double(p[0] - 3, p[1] - 3, 6, 6));
            }
            case "alert" -> {
                Path2D t = new Path2D.Double();
                t.moveTo(12, 3.5); t.lineTo(21.5, 20); t.lineTo(2.5, 20); t.closePath();
                g.draw(t);
                g.draw(new Line2D.Double(12, 9.5, 12, 14.5));
                g.fill(new Ellipse2D.Double(11, 16.3, 2, 2));
            }
            case "risk" -> {
                g.draw(new Arc2D.Double(3, 5, 18, 18, 0, 180, Arc2D.OPEN));
                g.draw(new Line2D.Double(12, 14, 17, 8.5));
                g.fill(new Ellipse2D.Double(10.2, 12.2, 3.6, 3.6));
            }
            case "clock" -> {
                g.draw(new Ellipse2D.Double(3.5, 3.5, 17, 17));
                g.draw(new Line2D.Double(12, 7.5, 12, 12));
                g.draw(new Line2D.Double(12, 12, 15.5, 14));
            }
            case "history" -> {
                g.draw(new Arc2D.Double(4, 4, 16, 16, 45, 300, Arc2D.OPEN));
                g.draw(new Line2D.Double(4, 4, 4, 9));
                g.draw(new Line2D.Double(4, 4, 9, 4));
                g.draw(new Line2D.Double(12, 8, 12, 12));
                g.draw(new Line2D.Double(12, 12, 16, 14));
            }
            case "settings" -> {
                g.draw(new Ellipse2D.Double(5, 5, 14, 14));
                g.draw(new Ellipse2D.Double(9, 9, 6, 6));
                for (int i = 0; i < 8; i++) {
                    g.rotate(Math.PI / 4, 12, 12);
                    g.draw(new Line2D.Double(12, 2.5, 12, 5));
                }
            }
            case "shield" -> {
                Path2D p = new Path2D.Double();
                p.moveTo(12, 2.8); p.lineTo(20, 6); p.lineTo(20, 12);
                p.curveTo(20, 17, 16.5, 20.2, 12, 21.7);
                p.curveTo(7.5, 20.2, 4, 17, 4, 12);
                p.lineTo(4, 6); p.closePath();
                g.draw(p);
                Path2D ck = new Path2D.Double();
                ck.moveTo(8.3, 12.2); ck.lineTo(11, 15); ck.lineTo(16, 9.2);
                g.draw(ck);
            }
            case "pulse" -> {
                Path2D p = new Path2D.Double();
                p.moveTo(2, 12); p.lineTo(7, 12); p.lineTo(9.5, 5); p.lineTo(13.5, 19); p.lineTo(16, 12); p.lineTo(22, 12);
                g.draw(p);
            }
            case "bolt" -> {
                Path2D p = new Path2D.Double();
                p.moveTo(13.5, 2.5); p.lineTo(5, 13.5); p.lineTo(11, 13.5); p.lineTo(10, 21.5); p.lineTo(19, 10); p.lineTo(13, 10); p.closePath();
                g.fill(p);
            }
            case "send" -> {
                Path2D p = new Path2D.Double();
                p.moveTo(3, 11); p.lineTo(21, 3); p.lineTo(14, 21); p.lineTo(11.5, 13); p.closePath();
                g.fill(p);
            }
            case "bot" -> {
                g.draw(new RoundRectangle2D.Double(4, 7.5, 16, 12, 5, 5));
                g.draw(new Line2D.Double(12, 3.5, 12, 7.5));
                g.fill(new Ellipse2D.Double(10.8, 2, 2.4, 2.4));
                g.fill(new Ellipse2D.Double(8, 11.8, 2.8, 2.8));
                g.fill(new Ellipse2D.Double(13.2, 11.8, 2.8, 2.8));
                g.draw(new Line2D.Double(9, 17, 15, 17));
            }
            case "chart" -> {
                g.draw(new Line2D.Double(4, 4, 4, 20));
                g.draw(new Line2D.Double(4, 20, 21, 20));
                Path2D p = new Path2D.Double();
                p.moveTo(7, 15); p.lineTo(11, 10); p.lineTo(14, 13); p.lineTo(20, 6);
                g.draw(p);
            }
            case "list" -> {
                for (int i = 0; i < 3; i++) {
                    g.fill(new Ellipse2D.Double(4, 5.5 + i * 6.2, 2.4, 2.4));
                    g.draw(new Line2D.Double(9, 6.7 + i * 6.2, 20, 6.7 + i * 6.2));
                }
            }
            case "orbit" -> {
                AffineTransform old = g.getTransform();
                g.rotate(Math.toRadians(-28), 12, 12);
                g.draw(new Ellipse2D.Double(1.5, 7.5, 21, 9));
                g.setTransform(old);
                g.fill(new Ellipse2D.Double(7.5, 7.5, 9, 9));
            }
            default -> g.draw(new Ellipse2D.Double(5, 5, 14, 14));
        }
        g.dispose();
    }
}
