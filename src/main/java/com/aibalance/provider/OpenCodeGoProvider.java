package com.aibalance.provider;

import com.aibalance.model.AccountConfig;
import com.aibalance.model.BalanceSnapshot;
import com.aibalance.model.ProviderCapability;
import com.aibalance.model.ProviderId;
import com.aibalance.model.QuotaWindowInfo;
import com.aibalance.service.HttpSupport;
import com.fasterxml.jackson.databind.JsonNode;

import java.util.Map;

/**
 * OpenCode Go 订阅套餐（Go / Go Plus / Go Teams）专用 Provider。
 * 官方用量端点：GET {base}/zen/go/v1/usage
 * 返回订阅套餐各时间窗口（5 小时/每周/每月）的已用百分比与重置时间。
 * 三个档位共用同一接口与窗口结构；OpenCode Console 按量充值余额不适用本接口。
 *
 * <p>响应结构（{@code usage} 下的每个窗口为一个对象）：
 * <pre>{@code
 * {
 *   "usage": {
 *     "rolling": { "status": "ok", "percent": 23.4, "resetsAt": "2026-…" },
 *     "weekly":  { "status": "ok", "percent": 12.0, "resetsAt": "2026-…" },
 *     "monthly": { "status": "ok", "percent": 8.5,  "resetsAt": "2026-…" }
 *   }
 * }
 * }</pre>
 * 其中 {@code percent} 为「已用百分比」（0-100），剩余比例 = 100 - percent。
 */
public final class OpenCodeGoProvider implements BalanceProvider {

    private final HttpSupport http;
    private final ProviderId pid;

    public OpenCodeGoProvider(HttpSupport http, ProviderId pid) {
        this.http = http;
        this.pid = pid;
    }

    @Override
    public BalanceSnapshot check(AccountConfig config) {
        String base = normalize(config.getBaseUrl());
        if (base == null) {
            return BalanceSnapshot.of(pid, config.getId(), config.getName(),
                    BalanceSnapshot.Status.ERROR).message("需要配置 Base URL").build();
        }
        if (!config.hasValidKey()) {
            return BalanceSnapshot.of(pid, config.getId(), config.getName(),
                    BalanceSnapshot.Status.NOT_CONFIGURED).message("尚未配置 API Key").build();
        }

        try {
            HttpSupport.Response resp = http.get(base + "/zen/go/v1/usage",
                    Map.of("Authorization", "Bearer " + config.getApiKey().strip(),
                            "Accept", "application/json"));
            if (resp.status() == 401 || resp.status() == 403) {
                String detail = DeepSeekProvider.firstError(resp.body());
                return BalanceSnapshot.of(pid, config.getId(), config.getName(),
                        BalanceSnapshot.Status.UNAUTHORIZED)
                        .message(detail.isBlank() ? "API Key 无效或无权限" : detail).build();
            }
            if (resp.status() != 200) {
                return BalanceSnapshot.of(pid, config.getId(), config.getName(),
                        BalanceSnapshot.Status.ERROR)
                        .message("查询失败: HTTP " + resp.status()).build();
            }
            JsonNode root = resp.bodyAsJson();
            if (root == null || !root.has("usage") || !root.get("usage").isObject()) {
                return BalanceSnapshot.of(pid, config.getId(), config.getName(),
                        BalanceSnapshot.Status.ERROR).message("响应缺少 usage 数据").build();
            }
            return buildSnapshot(config, root.get("usage"));
        } catch (HttpSupport.HttpFailure e) {
            return BalanceSnapshot.of(pid, config.getId(), config.getName(),
                            e.isNetwork() ? BalanceSnapshot.Status.TIMEOUT : BalanceSnapshot.Status.ERROR)
                    .message(e.getMessage()).build();
        } catch (Exception e) {
            return BalanceSnapshot.of(pid, config.getId(), config.getName(),
                            BalanceSnapshot.Status.ERROR)
                    .message("解析失败: " + e.getClass().getSimpleName()).build();
        }
    }

    private BalanceSnapshot buildSnapshot(AccountConfig config, JsonNode usage) {
        return parseUsage(pid, config.getId(), config.getName(), usage);
    }

    /** 解析套餐用量响应（包内可见，供单元测试）。 */
    static BalanceSnapshot parseUsage(ProviderId pid, String accountId, String accountName, JsonNode usage) {
        BalanceSnapshot.Builder builder = BalanceSnapshot.ok(pid, accountId, accountName);

        // 依次读取官方窗口：5 小时滚动 / 每周 / 每月
        Window rolling = parseWindow(usage, "rolling");
        Window weekly = parseWindow(usage, "weekly");
        Window monthly = parseWindow(usage, "monthly");
        Window primary = rolling != null ? rolling : (weekly != null ? weekly : monthly);

        if (primary == null) {
            return BalanceSnapshot.of(pid, accountId, accountName,
                    BalanceSnapshot.Status.ERROR).message("响应中未找到有效套餐窗口").build();
        }

        // 主展示：取当前可用的最小周期（5 小时滚动 > 每周 > 每月），而不是固定写死 5 小时。
        // 主窗口只作为大进度条展示，不再重复加入明细；其重置时间默认排在明细最前紧贴进度条。
        String primaryLabel = rolling != null ? "5 小时窗口剩余"
                : weekly != null ? "每周窗口剩余" : "每月窗口剩余";
        builder.label(primaryLabel).currency("%").amount(primary.remainingPercent());
        builder.percent(primary.remainingPercent());
        addWindowReset(builder, primary);

        // 更长的窗口保留额度明细与重置时间，供展示条目和悬浮球提取；主窗口不重复。
        if (weekly != null && weekly != primary) {
            addWindowDetail(builder, weekly, "每周窗口");
        }
        if (monthly != null && monthly != primary) {
            addWindowDetail(builder, monthly, "每月窗口");
        }
        // 官方换算：5 小时 = 月额度 20%，周 = 月额度 50%，即上限权重 2 : 5 : 10。
        builder.quotaWindow(new QuotaWindowInfo("primary", primary.displayName,
                primary.periodMinutes, primary.remainingPercent(), primary.capWeight,
                primary.resetsAt, true));
        if (weekly != null && weekly != primary) {
            builder.quotaWindow(new QuotaWindowInfo("detail|每周窗口", "每周窗口",
                    weekly.periodMinutes, weekly.remainingPercent(), weekly.capWeight,
                    weekly.resetsAt, false));
        }
        if (monthly != null && monthly != primary) {
            builder.quotaWindow(new QuotaWindowInfo("detail|每月窗口", "每月窗口",
                    monthly.periodMinutes, monthly.remainingPercent(), monthly.capWeight,
                    monthly.resetsAt, false));
        }

        return builder.build();
    }

    /** 解析单个窗口：percent 为已用百分比（0-100），剩余 = 100 - percent。 */
    private static Window parseWindow(JsonNode usage, String name) {
        JsonNode w = usage == null ? null : usage.get(name);
        if (w == null || !w.isObject()) {
            return null;
        }
        Double usedPercent = JsonSupport.number(w, "percent");
        if (usedPercent == null) {
            return null;
        }
        if ("rate-limited".equalsIgnoreCase(JsonSupport.text(w, "status"))) {
            usedPercent = 100.0;
        }
        String resetsAt = JsonSupport.text(w, "resetsAt");
        String displayName = switch (name) {
            case "rolling" -> "5 小时滚动窗口";
            case "weekly" -> "每周窗口";
            case "monthly" -> "每月窗口";
            default -> name;
        };
        String resetLabel = switch (name) {
            case "rolling" -> "5 小时重置";
            case "weekly" -> "每周窗口重置";
            case "monthly" -> "每月窗口重置";
            default -> displayName + "重置";
        };
        double periodMinutes = switch (name) {
            case "rolling" -> 300.0;
            case "weekly" -> 10080.0;
            case "monthly" -> 43200.0;
            default -> 0.0;
        };
        double capWeight = switch (name) {
            case "rolling" -> 2.0;
            case "weekly" -> 5.0;
            case "monthly" -> 10.0;
            default -> -1.0;
        };
        return new Window(displayName, Math.max(0, Math.min(100, usedPercent)),
                resetsAt == null ? null : resetsAt, resetLabel, periodMinutes, capWeight);
    }

    private static void addWindowDetail(BalanceSnapshot.Builder builder, Window w, String label) {
        if (w == null) {
            return;
        }
        builder.detail(label, String.format("剩余 %.1f%%", w.remainingPercent()));
        if (w.resetsAt != null && !w.resetsAt.isBlank()) {
            builder.detail(label + "重置", w.resetsAt);
        }
    }

    private static void addWindowReset(BalanceSnapshot.Builder builder, Window w) {
        if (w != null && w.resetsAt != null && !w.resetsAt.isBlank()) {
            builder.detail(w.resetLabel, w.resetsAt);
        }
    }

    /** 一个套餐窗口的解析结果。 */
    private static final class Window {
        final String displayName;
        final double usedPercent;
        final String resetsAt;
        final String resetLabel;
        final double periodMinutes;
        final double capWeight;

        Window(String displayName, double usedPercent, String resetsAt, String resetLabel,
               double periodMinutes, double capWeight) {
            this.displayName = displayName;
            this.usedPercent = usedPercent;
            this.resetsAt = resetsAt;
            this.resetLabel = resetLabel;
            this.periodMinutes = periodMinutes;
            this.capWeight = capWeight;
        }

        double remainingPercent() {
            return 100.0 - usedPercent;
        }
    }

    private static String normalize(String baseUrl) {
        if (baseUrl == null) {
            return null;
        }
        String s = baseUrl.strip();
        if (s.isEmpty()) {
            return null;
        }
        while (s.endsWith("/")) {
            s = s.substring(0, s.length() - 1);
        }
        return s;
    }
}
