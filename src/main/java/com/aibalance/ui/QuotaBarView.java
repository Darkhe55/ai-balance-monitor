package com.aibalance.ui;

import javafx.scene.canvas.Canvas;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.layout.Region;
import javafx.scene.paint.Color;

/**
 * 套餐额度进度条（Canvas 绘制）：
 * 实心 = 当前可用；灰色斜纹 = 账面剩余但被更大周期限制；琥珀菱形 = 有效上限/瓶颈；
 * 锁图标与红边 = 被更大周期阻断（由调用方在行首/数值旁绘制）。
 */
final class QuotaBarView extends Region {
    private final Canvas canvas = new Canvas();
    private final boolean light;
    private final boolean gradient;
    private double rawPercent;
    private double effectivePercent;
    private boolean blocked;
    private boolean bottleneck;

    QuotaBarView(double height, boolean light) {
        this(height, light, true);
    }

    /** AccountCard 保留原主题强调色；悬浮球沿用原来的剩余比例渐变配色。 */
    QuotaBarView(double height, boolean light, boolean gradient) {
        this.light = light;
        this.gradient = gradient;
        setMinHeight(height);
        setPrefHeight(height);
        setMaxHeight(height);
        setMaxWidth(Double.MAX_VALUE);
        getChildren().add(canvas);
        setMouseTransparent(true);
    }

    void setState(double rawPercent, double effectivePercent, boolean blocked, boolean bottleneck) {
        this.rawPercent = clamp(rawPercent);
        this.effectivePercent = clamp(Math.min(rawPercent, effectivePercent));
        this.blocked = blocked;
        this.bottleneck = bottleneck;
        draw();
    }

    @Override
    protected void layoutChildren() {
        double w = getWidth();
        double h = getHeight();
        if (w <= 0 || h <= 0) {
            return;
        }
        if (canvas.getWidth() != w) {
            canvas.setWidth(w);
        }
        if (canvas.getHeight() != h) {
            canvas.setHeight(h);
        }
        draw();
    }

    private void draw() {
        double w = canvas.getWidth();
        double h = canvas.getHeight();
        if (w <= 0 || h <= 0) {
            return;
        }
        GraphicsContext g = canvas.getGraphicsContext2D();
        g.clearRect(0, 0, w, h);
        Color track = color(light ? "#ebe4f2" : "#392f45");
        Color ghost = color(light ? "#e6dfed" : "#443a53");
        Color hatch = color(light ? "#a596b6" : "#9585aa");
        Color amber = color(light ? "#aa7314" : "#f3c169");
        Color red = color(light ? "#c53450" : "#ff707f");
        double rawPct = clamp(rawPercent);
        double effPct = clamp(effectivePercent);
        double rawW = w * rawPct / 100.0;
        double effW = w * effPct / 100.0;
        double radius = h;

        g.setFill(track);
        g.fillRoundRect(0, 0, w, h, radius, radius);

        if (blocked) {
            if (rawW > 0.1) {
                drawHatch(g, 0, rawW, h, ghost, hatch);
                drawDiamond(g, rawW, h / 2.0, Math.max(3.0, h * 0.42), red);
            }
            g.setStroke(red);
            g.setLineWidth(1.0);
            g.strokeRoundRect(0.5, 0.5, Math.max(0, w - 1), Math.max(0, h - 1), radius, radius);
            return;
        }
        if (rawW <= 0.1) {
            return;
        }
        if (effPct > 0.001) {
            double sw = Math.min(w, Math.max(effW, Math.min(h, w)));
            boolean warningBottleneck = showBottleneckMark(effPct, bottleneck);
            boolean constrained = effPct < rawPct - 0.05;
            Color fill = warningBottleneck || constrained
                    ? amber
                    : gradient ? color(FloatingBallView.progressColor(effPct))
                    : accent(light);
            g.setFill(fill);
            g.fillRoundRect(0, 0, sw, h, radius, radius);
            if (warningBottleneck && rawPct >= effPct - 0.05) {
                drawDiamond(g, rawW, h / 2.0, Math.max(3.0, h * 0.42), amber);
            }
        }
        if (rawPct > effPct + 0.01) {
            double sx = Math.max(effW, effPct > 0.001 ? Math.min(h, w) : 0);
            drawHatch(g, sx, rawW, h, ghost, hatch);
            drawDiamond(g, effW, h / 2.0, Math.max(3.0, h * 0.42), amber);
        }
    }

    private void drawHatch(GraphicsContext g, double sx, double ex, double h,
                           Color ghost, Color hatch) {
        if (ex <= sx + 0.1) {
            return;
        }
        g.setFill(ghost);
        g.fillRoundRect(sx, 0, ex - sx, h, h, h);
        g.save();
        g.beginPath();
        g.rect(sx, 0, ex - sx, h);
        g.clip();
        g.setStroke(hatch);
        g.setLineWidth(1.1);
        double step = Math.max(4.0, h);
        for (double x = sx - h; x < ex + h; x += step) {
            g.strokeLine(x, h, x + h, 0);
        }
        g.restore();
    }

    private static void drawDiamond(GraphicsContext g, double cx, double cy,
                                    double r, Color fill) {
        if (cx < 0) {
            cx = 0;
        }
        g.setFill(fill);
        g.fillPolygon(new double[]{cx, cx + r, cx, cx - r},
                new double[]{cy - r, cy, cy + r, cy}, 4);
    }

    private static Color color(String web) {
        return Color.web(web);
    }

    /** 只有剩余不高的实际瓶颈才提示；健康的窗口（例如 96%）保持原配色且不显示菱形。 */
    static boolean showBottleneckMark(double effectivePercent, boolean bottleneck) {
        return bottleneck && effectivePercent <= 50.0;
    }

    private static Color accent(boolean light) {
        return Color.web(light ? "#2f67f6" : "#b04a76");
    }

    static String cssStateColor(boolean light, boolean blocked, boolean bottleneck, boolean zero) {
        if (blocked || zero) {
            return light ? "#c53450" : "#ff707f";
        }
        if (bottleneck) {
            return light ? "#aa7314" : "#f3c169";
        }
        return null;
    }

    static String redCss(boolean light) {
        return light ? "#c53450" : "#ff707f";
    }

    static String amberCss(boolean light) {
        return light ? "#aa7314" : "#f3c169";
    }

    private static double clamp(double v) {
        return Math.max(0.0, Math.min(100.0, v));
    }
}
