package com.aibalance.provider;

import com.aibalance.model.AccountConfig;
import com.aibalance.model.BalanceSnapshot;
import com.aibalance.model.ProviderId;
import com.aibalance.model.QuotaWindowInfo;
import com.aibalance.service.HttpSupport;
import com.fasterxml.jackson.databind.JsonNode;

import java.util.Locale;
import java.util.Map;

/**
 * Kimi Code（Kimi 会员权益）套餐额度查询。
 *
 * <p>接口：{@code GET {base}/coding/v1/usages}（Bearer 为 Kimi Code 控制台创建的 API Key）
 * <ul>
 *   <li>国内默认：https://api.kimi.com；海外：https://api.kimi.ai</li>
 *   <li>会员 API Key 与登录设备共享同一套 Kimi Code 配额，和开放平台按量付费 Key 不通用。</li>
 * </ul>
 *
 * <p>该额度接口未写入官方公开 API 文档，由社区多个项目实测确认（coding-usage-bar、
 * dsh-quota-panel、opencode-quota-usage、hermes-quota-plugin 等），字段可能随官方更新而变化。
 * 当前响应同时存在两代结构：
 * <pre>
 * 旧版：limits[] {duration, limit, used, remaining}
 *       + 顶层 usage {limit, used, remaining}（周请求池）
 * 新版：limits[] {window {duration, timeUnit}, detail {limit, used, remaining, resetTime}}
 *       + usages {limit_5h, limit_month_total, limit_month_code}
 *       （每项含 used_ratio、reset_time；老会员可能另有周额度）
 * </pre>
 * 本解析器兼容上述结构，并优先展示 5 小时窗口，同时展示月总额度、月 Code 额度和老会员周窗口。
 *
 * <p>本入口只查询会员套餐额度，不显示开放平台的现金/代金券余额；后者请使用
 * 「Kimi 月之暗面（中国区）」或「Kimi（国际区）」入口（官方 /v1/users/me/balance）。
 */
public final class KimiCodingProvider implements BalanceProvider {

    /** 国内默认 API 根地址（Kimi Code） */
    private static final String DEFAULT_BASE_CN = "https://api.kimi.com";
    private static final String USAGES_PATH = "/coding/v1/usages";

    private final HttpSupport http;

    public KimiCodingProvider(HttpSupport http) {
        this.http = http;
    }

    @Override
    public BalanceSnapshot check(AccountConfig config) {
        if (!config.hasValidKey()) {
            return BalanceSnapshot.of(ProviderId.KIMI_CODING, config.getId(), config.getName(),
                    BalanceSnapshot.Status.NOT_CONFIGURED).message("尚未配置 API Key").build();
        }
        String base = normalize(config.getBaseUrl());
        if (base == null) {
            return BalanceSnapshot.of(ProviderId.KIMI_CODING, config.getId(), config.getName(),
                    BalanceSnapshot.Status.ERROR).message("Base URL 无效").build();
        }
        try {
            HttpSupport.Response resp = http.get(base + USAGES_PATH,
                    Map.of("Authorization", "Bearer " + config.getApiKey().strip(),
                            "Accept", "application/json"));
            if (resp.status() == 401 || resp.status() == 403) {
                return BalanceSnapshot.of(ProviderId.KIMI_CODING, config.getId(), config.getName(),
                        BalanceSnapshot.Status.UNAUTHORIZED)
                        .message("需要 Kimi Code 会员 API Key（在 Kimi Code 控制台创建，与开放平台 Key 不通用）").build();
            }
            if (resp.status() != 200) {
                return BalanceSnapshot.of(ProviderId.KIMI_CODING, config.getId(), config.getName(),
                        BalanceSnapshot.Status.ERROR)
                        .message("HTTP " + resp.status() + " " + DeepSeekProvider.firstError(resp.body())).build();
            }
            JsonNode root = resp.bodyAsJson();
            if (root == null) {
                return BalanceSnapshot.of(ProviderId.KIMI_CODING, config.getId(), config.getName(),
                        BalanceSnapshot.Status.ERROR).message("响应格式异常").build();
            }
            return fromJson(config.getId(), config.getName(), root);
        } catch (HttpSupport.HttpFailure e) {
            return BalanceSnapshot.of(ProviderId.KIMI_CODING, config.getId(), config.getName(),
                            e.isNetwork() ? BalanceSnapshot.Status.TIMEOUT : BalanceSnapshot.Status.ERROR)
                    .message(e.getMessage()).build();
        } catch (Exception e) {
            return BalanceSnapshot.of(ProviderId.KIMI_CODING, config.getId(), config.getName(),
                            BalanceSnapshot.Status.ERROR)
                    .message("解析失败: " + e.getClass().getSimpleName()).build();
        }
    }

    /** 解析用量响应（可独立测试）。 */
    static BalanceSnapshot fromJson(String accountId, String accountName, JsonNode root) {
        if (root == null || !root.isObject()) {
            return BalanceSnapshot.of(ProviderId.KIMI_CODING, accountId, accountName,
                    BalanceSnapshot.Status.ERROR).message("响应格式异常").build();
        }

        JsonNode usages = root.get("usages");
        // 5 小时窗口：新版 limits[].window.duration/detail 或旧版 limits[].duration，缺失时回退 usages.limit_5h
        UsageWindow fiveLimit = findLimitWindow(root, 300.0, 180.5);
        UsageWindow fiveRatio = usageWindow(usages == null ? null : usages.get("limit_5h"));
        UsageWindow fiveHour = mergeReset(fiveLimit, fiveRatio);

        // 周窗口：新版 limits 中的 7 天窗口 / usages 的周键，旧版为顶层 usage
        UsageWindow weeklyLimit = findLimitWindow(root, 10080.0, 2880.0);
        UsageWindow weeklyUsage = findWeeklyUsage(usages);
        UsageWindow weekly = mergeReset(weeklyLimit, weeklyUsage);
        if (weekly == null) {
            weekly = usageWindow(root.get("usage"));
        } else {
            weekly = mergeReset(weekly, usageWindow(root.get("usage")));
        }

        // 月总额度 / 月 Code 额度：新版 usages 对象（used_ratio 为 0..1 的已用比例）
        UsageWindow monthlyTotal = usageWindow(usages == null ? null : usages.get("limit_month_total"));
        UsageWindow monthlyCode = usageWindow(usages == null ? null : usages.get("limit_month_code"));

        if (fiveHour == null && weekly == null && monthlyTotal == null && monthlyCode == null) {
            return BalanceSnapshot.of(ProviderId.KIMI_CODING, accountId, accountName,
                    BalanceSnapshot.Status.ERROR)
                    .message("未解析到会员额度窗口（请使用 Kimi Code 控制台创建的 API Key）").build();
        }

        // 主进度条取当前可用的最小周期：5 小时 > 周 > 月（月总额度优先于月 Code 额度）。
        // 主窗口是卡片顶部与悬浮球账户级主进度条的来源，不再重复写入可配置明细。
        UsageWindow primary = fiveHour != null ? fiveHour
                : weekly != null ? weekly
                : monthlyTotal != null ? monthlyTotal : monthlyCode;
        String primaryLabel;
        if (fiveHour != null) {
            primaryLabel = "5 小时窗口剩余";
        } else if (weekly != null) {
            primaryLabel = "周窗口剩余";
        } else if (monthlyTotal != null) {
            primaryLabel = "月总额度剩余";
        } else {
            primaryLabel = "月 Code 额度剩余";
        }
        double remaining = remainingPercent(primary.usedPercent);

        BalanceSnapshot.Builder builder = BalanceSnapshot.ok(ProviderId.KIMI_CODING, accountId, accountName)
                .label(primaryLabel).currency("%");
        builder.amount(remaining);
        builder.percent(remaining);

        // 主窗口只保留重置时间（5 小时沿用 MiniMax 的「5 小时重置」文案），不再生成第二个 5 小时进度条。
        addNonPrimaryDetail(builder, "5 小时窗口", "5 小时重置", fiveHour, primary);
        addNonPrimaryDetail(builder, "周窗口", "周窗口重置", weekly, primary);
        addNonPrimaryDetail(builder, "月总额度", "月总额度重置", monthlyTotal, primary);
        addNonPrimaryDetail(builder, "月 Code 额度", "月 Code 额度重置", monthlyCode, primary);
        // Kimi 当前官方口径只公开 5 小时滚动频率与共享月总额度，没有公开跨周期换算比例；
        // 只提供原始剩余量和周期层级，用于硬阻断与灰斜纹，不做百分比取最小值的伪换算。
        addQuotaWindow(builder, fiveHour, primary, "detail|5 小时窗口", "5 小时窗口", 300.0);
        addQuotaWindow(builder, weekly, primary, "detail|周窗口", "周窗口", 10080.0);
        addQuotaWindow(builder, monthlyTotal, primary, "detail|月总额度", "月总额度", 43200.0);
        addQuotaWindow(builder, monthlyCode, primary, "detail|月 Code 额度", "月 Code 额度", 43200.0);
        builder.detail("计量口径", "Kimi Code 会员订阅额度（API Key 与登录设备共享；加油包余额以控制台为准）");
        return builder.build();
    }

    private static void addQuotaWindow(BalanceSnapshot.Builder builder, UsageWindow window,
                                       UsageWindow primary, String detailKey, String label,
                                       double periodMinutes) {
        if (window == null) {
            return;
        }
        boolean isPrimary = window == primary;
        builder.quotaWindow(new QuotaWindowInfo(isPrimary ? "primary" : detailKey, label,
                periodMinutes, remainingPercent(window.usedPercent), null, window.resetTime, isPrimary));
    }

    /** 找到 duration 接近目标分钟数的 limits 窗口，并解析其中的 detail（同时兼容旧版扁平字段）。 */
    private static UsageWindow findLimitWindow(JsonNode root, double targetMinutes, double toleranceMinutes) {
        JsonNode limits = root.get("limits");
        if (limits == null || !limits.isArray()) {
            return null;
        }
        UsageWindow best = null;
        double bestDelta = Double.MAX_VALUE;
        for (JsonNode lim : limits) {
            Double duration = durationMinutes(lim);
            if (duration == null) {
                continue;
            }
            double delta = Math.abs(duration - targetMinutes);
            if (delta > toleranceMinutes || delta >= bestDelta) {
                continue;
            }
            JsonNode detail = lim.get("detail");
            JsonNode fields = detail != null && detail.isObject() ? detail : lim;
            UsageWindow window = usageWindow(fields);
            if (window == null) {
                continue;
            }
            // 重置时间有时只出现在外层 limits[] 对象上，detail 没有时再回退读取
            if (window.resetTime == null) {
                String reset = resetTime(lim);
                if (reset != null) {
                    window = window.withReset(reset);
                }
            }
            best = window;
            bestDelta = delta;
        }
        return best;
    }

    /** 从 limits[] 的 window 对象（或旧版顶层）读取窗口时长并统一为分钟。 */
    private static Double durationMinutes(JsonNode lim) {
        JsonNode window = lim.get("window");
        JsonNode source = window != null && window.isObject() ? window : lim;
        Double duration = JsonSupport.number(source, "duration");
        if (duration == null) {
            duration = JsonSupport.number(lim, "durationInMins");
        }
        if (duration == null) {
            duration = JsonSupport.number(lim, "duration");
        }
        if (duration == null) {
            return null;
        }
        String unit = JsonSupport.text(source, "timeUnit");
        if (unit == null) {
            unit = JsonSupport.text(lim, "timeUnit");
        }
        if (unit != null) {
            String u = unit.toUpperCase(Locale.ROOT);
            if (u.contains("HOUR")) {
                duration *= 60.0;
            } else if (u.contains("DAY")) {
                duration *= 1440.0;
            } else if (u.contains("SECOND")) {
                duration /= 60.0;
            }
        }
        return duration;
    }

    /**
     * 解析一个额度项：同时支持新版的 used_ratio（0..1 的已用比例）和旧版的 limit/used/remaining。
     * 返回 null 表示该项没有可解析的额度信息。
     */
    private static UsageWindow usageWindow(JsonNode node) {
        if (node == null || !node.isObject()) {
            return null;
        }
        String reset = resetTime(node);
        Double ratio = JsonSupport.number(node, "used_ratio");
        if (ratio == null) {
            ratio = JsonSupport.number(node, "usedRatio");
        }
        if (ratio != null) {
            double usedPercent = clampPercent(ratio * 100.0);
            return new UsageWindow(usedPercent, ratioText(usedPercent), reset);
        }
        Double limit = JsonSupport.number(node, "limit");
        Double used = JsonSupport.number(node, "used");
        Double remaining = JsonSupport.number(node, "remaining");
        if (limit == null || limit <= 0.0) {
            return null;
        }
        if (used == null && remaining != null) {
            used = limit - remaining;
        }
        if (used == null) {
            return null;
        }
        double usedPercent = clampPercent(used / limit * 100.0);
        return new UsageWindow(usedPercent, limitText(used, limit, usedPercent), reset);
    }

    /** 新版 usages 可能包含周额度键（老会员）；也兼容 limit_week/limit_7d 等命名。 */
    private static UsageWindow findWeeklyUsage(JsonNode usages) {
        if (usages == null || !usages.isObject()) {
            return null;
        }
        UsageWindow known = usageWindow(usages.get("limit_weekly"));
        if (known == null) {
            known = usageWindow(usages.get("limit_week"));
        }
        if (known == null) {
            known = usageWindow(usages.get("limit_week_total"));
        }
        if (known == null) {
            known = usageWindow(usages.get("limit_7d"));
        }
        if (known != null) {
            return known;
        }
        var fields = usages.fields();
        while (fields.hasNext()) {
            var entry = fields.next();
            String key = entry.getKey().toLowerCase(Locale.ROOT);
            if (key.contains("week") || key.contains("7d")) {
                UsageWindow window = usageWindow(entry.getValue());
                if (window != null) {
                    return window;
                }
            }
        }
        return null;
    }

    /** 非主窗口：写入可配置的额度明细及其重置时间；主窗口不重复写入额度明细，仅保留重置时间。 */
    private static void addNonPrimaryDetail(BalanceSnapshot.Builder builder, String label, String resetLabel,
                                            UsageWindow window, UsageWindow primary) {
        if (window == null) {
            return;
        }
        if (window != primary) {
            builder.detail(label, window.text);
        }
        if (window.resetTime != null) {
            builder.detail(resetLabel, window.resetTime);
        }
    }

    /** 优先使用含绝对用量的窗口；另一份来源只用于补齐缺失的重置时间。 */
    private static UsageWindow mergeReset(UsageWindow base, UsageWindow fallback) {
        if (base == null) {
            return fallback;
        }
        if (base.resetTime == null && fallback != null && fallback.resetTime != null) {
            return base.withReset(fallback.resetTime);
        }
        return base;
    }

    private static String resetTime(JsonNode node) {
        String reset = JsonSupport.text(node, "reset_time");
        if (reset == null || reset.isBlank()) {
            reset = JsonSupport.text(node, "resetTime");
        }
        return reset == null || reset.isBlank() ? null : reset.strip();
    }

    private static double clampPercent(double value) {
        return Math.max(0.0, Math.min(100.0, value));
    }

    private static double remainingPercent(double usedPercent) {
        return Math.max(0.0, Math.min(100.0, 100.0 - usedPercent));
    }

    private static String limitText(double used, double limit, double usedPercent) {
        return String.format("已用 %s / %s · 已用 %.0f%% · 剩余 %.0f%%",
                trim(used), trim(limit), usedPercent, remainingPercent(usedPercent));
    }

    private static String ratioText(double usedPercent) {
        return String.format("已用 %.1f%% · 剩余 %.1f%%", usedPercent, remainingPercent(usedPercent));
    }

    private static String trim(double v) {
        return v == Math.floor(v) ? String.valueOf((long) v) : String.format("%.2f", v);
    }

    private static String normalize(String baseUrl) {
        if (baseUrl == null || baseUrl.isBlank()) {
            return DEFAULT_BASE_CN;
        }
        String s = baseUrl.strip();
        while (s.endsWith("/")) {
            s = s.substring(0, s.length() - 1);
        }
        // 容错：允许用户填到 /coding 一级（设置里的标准默认值仍是 https://api.kimi.com）
        if (s.endsWith("/coding")) {
            s = s.substring(0, s.length() - "/coding".length());
        }
        while (s.endsWith("/")) {
            s = s.substring(0, s.length() - 1);
        }
        return s.isEmpty() ? DEFAULT_BASE_CN : s;
    }

    static final class UsageWindow {
        final double usedPercent;
        final String text;
        final String resetTime;

        UsageWindow(double usedPercent, String text, String resetTime) {
            this.usedPercent = usedPercent;
            this.text = text;
            this.resetTime = resetTime;
        }

        UsageWindow withReset(String reset) {
            return new UsageWindow(usedPercent, text, reset);
        }
    }
}
