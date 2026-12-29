package com.aibalance.ui;

import javafx.scene.canvas.Canvas;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.paint.Color;

/** 额度状态的纯图形标记：红锁（阻断）/ 琥珀菱形（瓶颈）。 */
final class QuotaStateMark {
    private QuotaStateMark() {
    }

    static Canvas lock(boolean light, double size) {
        Canvas c = new Canvas(size, size);
        GraphicsContext g = c.getGraphicsContext2D();
        Color red = Color.web(light ? "#c53450" : "#ff707f");
        g.setStroke(red);
        g.setLineWidth(Math.max(1.4, size * 0.11));
        g.strokeOval(size * 0.27, size * 0.06, size * 0.46, size * 0.55);
        g.setFill(red);
        g.fillRoundRect(size * 0.15, size * 0.40, size * 0.70, size * 0.55,
                size * 0.16, size * 0.16);
        return c;
    }

    static Canvas diamond(boolean light, double size) {
        Canvas c = new Canvas(size, size);
        GraphicsContext g = c.getGraphicsContext2D();
        Color amber = Color.web(light ? "#aa7314" : "#f3c169");
        double cx = size / 2.0;
        double cy = size / 2.0;
        double r = size * 0.36;
        g.setFill(amber);
        g.fillPolygon(new double[]{cx, cx + r, cx, cx - r},
                new double[]{cy - r, cy, cy + r, cy}, 4);
        return c;
    }

    static Canvas state(boolean light, boolean blocked, boolean bottleneck, double size) {
        if (blocked) {
            return lock(light, size);
        }
        if (bottleneck) {
            return diamond(light, size);
        }
        return null;
    }
}
