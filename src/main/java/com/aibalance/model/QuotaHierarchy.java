package com.aibalance.model;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 多周期额度层级计算。
 *
 * <p>每个窗口只受“自身 + 更大周期窗口”的限制：先按各窗口的官方额度权重归一化剩余量，
 * 取这些约束中的最小剩余量，再换算回该窗口自身额度的百分比。这样日/周/月窗口也会被
 * 更大的窗口限制，而不只是限制主进度条。
 *
 * <p>若更大窗口的换算比例未知（capWeight == null），不做数值推导；但只要该窗口原始剩余
 * 为 0（真正耗尽），所有受它限制的较小窗口都会被硬阻断。避免把“周剩余 25%”错误地当成
 * “5 小时剩余 25%”。
 */
public final class QuotaHierarchy {
    private static final double EPS = 0.015;

    private QuotaHierarchy() {
    }

    public static final class State {
        private final QuotaWindowInfo window;
        private final double effectivePercent;
        private final boolean blocked;
        private final boolean bottleneck;

        State(QuotaWindowInfo window, double effectivePercent, boolean blocked, boolean bottleneck) {
            this.window = window;
            this.effectivePercent = Math.max(0.0, Math.min(100.0, effectivePercent));
            this.blocked = blocked;
            this.bottleneck = bottleneck;
        }

        public QuotaWindowInfo window() {
            return window;
        }

        public double effectivePercent() {
            return effectivePercent;
        }

        public boolean blocked() {
            return blocked;
        }

        public boolean bottleneck() {
            return bottleneck;
        }

        public boolean constrained() {
            return effectivePercent < window.rawRemainingPercent() - 0.05;
        }
    }

    /** 返回 key → 窗口状态；快照没有结构化窗口时返回空 Map（旧行为不变）。 */
    public static Map<String, State> evaluate(BalanceSnapshot snapshot) {
        if (snapshot == null) {
            return Map.of();
        }
        List<QuotaWindowInfo> windows = snapshot.quotaWindows();
        if (windows.isEmpty()) {
            return Map.of();
        }
        double minNormalized = Double.MAX_VALUE;
        int knownCapWindows = 0;
        boolean anyExhausted = false;
        for (QuotaWindowInfo w : windows) {
            if (w.rawRemainingPercent() <= EPS) {
                anyExhausted = true;
            }
            if (w.capWeight() != null) {
                knownCapWindows++;
                double normalized = w.capWeight() * w.rawRemainingPercent() / 100.0;
                if (normalized < minNormalized) {
                    minNormalized = normalized;
                }
            }
        }

        Map<String, State> out = new LinkedHashMap<>();
        for (QuotaWindowInfo w : windows) {
            boolean hardBlocked = false;
            for (QuotaWindowInfo larger : windows) {
                if (constrains(larger, w)
                        && larger.rawRemainingPercent() <= EPS) {
                    hardBlocked = true;
                    break;
                }
            }
            double effective = w.rawRemainingPercent();
            if (hardBlocked) {
                effective = 0.0;
            } else if (w.capWeight() != null) {
                double minAmount = Double.MAX_VALUE;
                boolean anyKnown = false;
                for (QuotaWindowInfo larger : windows) {
                    if (constrains(larger, w)
                            && larger.capWeight() != null) {
                        anyKnown = true;
                        minAmount = Math.min(minAmount,
                                larger.capWeight() * larger.rawRemainingPercent() / 100.0);
                    }
                }
                if (anyKnown) {
                    effective = Math.min(w.rawRemainingPercent(),
                            minAmount / w.capWeight() * 100.0);
                }
            }
            boolean blocked = hardBlocked || effective <= 0.0001;
            boolean bottleneck = knownCapWindows >= 2
                    && w.capWeight() != null
                    && Math.abs(w.capWeight() * w.rawRemainingPercent() / 100.0 - minNormalized) <= 0.0001;
            out.put(w.key(), new State(w, effective, blocked, bottleneck));
        }
        return Collections.unmodifiableMap(out);
    }

    /** 自身或严格更大的周期才约束当前窗口；同周期的两个独立额度（如月总额度/月 Code）互不当作更大周期。 */
    private static boolean constrains(QuotaWindowInfo larger, QuotaWindowInfo target) {
        double diff = larger.periodMinutes() - target.periodMinutes();
        return diff > 0.001 || (Math.abs(diff) <= 0.001 && larger.key().equals(target.key()));
    }
}
