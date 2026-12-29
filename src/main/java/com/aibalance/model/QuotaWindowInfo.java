package com.aibalance.model;

/**
 * 套餐额度窗口的结构化元数据：用于将多个周期的额度归一化，并推导更大周期对较小周期的限制。
 *
 * <p>{@code capWeight} 是窗口额度上限在同一换算体系中的相对权重（例如 OpenCode Go
 * 5 小时/周/月为 2/5/10，GLM 5 小时/周为 1/5）。不知道官方换算比例时该字段为 null，
 * UI 不得用各窗口原始百分比直接取最小值来伪造“实际可用”。
 *
 * <p>{@code rawRemainingPercent} 始终是接口原始剩余百分比（0..100），用于账面显示；
 * 实际限制后的有效比例由 {@link QuotaHierarchy} 计算。
 */
public final class QuotaWindowInfo {
    private final String key;
    private final String label;
    private final double periodMinutes;
    private final double rawRemainingPercent;
    private final Double capWeight;
    private final String resetTime;
    private final boolean primary;

    public QuotaWindowInfo(String key, String label, double periodMinutes,
                           double rawRemainingPercent, Double capWeight,
                           String resetTime, boolean primary) {
        this.key = key;
        this.label = label;
        this.periodMinutes = periodMinutes;
        this.rawRemainingPercent = clamp(rawRemainingPercent);
        this.capWeight = capWeight != null && capWeight > 0 ? capWeight : null;
        this.resetTime = resetTime;
        this.primary = primary;
    }

    private static double clamp(double v) {
        return Math.max(0.0, Math.min(100.0, v));
    }

    public String key() {
        return key;
    }

    public String label() {
        return label;
    }

    public double periodMinutes() {
        return periodMinutes;
    }

    public double rawRemainingPercent() {
        return rawRemainingPercent;
    }

    /** 同体系额度上限权重；null 表示官方换算比例未知。 */
    public Double capWeight() {
        return capWeight;
    }

    public String resetTime() {
        return resetTime;
    }

    public boolean primary() {
        return primary;
    }
}
