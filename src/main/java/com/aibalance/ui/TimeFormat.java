package com.aibalance.ui;

import com.aibalance.i18n.I18n;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;

/**
 * 时间展示统一入口。
 *
 * <p>主界面卡片使用绝对时间（{@code MM-dd HH:mm}，不随刷新倒计时跳秒），
 * 悬浮球使用相对倒计时（≥1 天显示日期，&lt;1 天显示小时，<1 小时显示分钟/秒），
 * 两者共用同一套时间解析（epoch 毫秒/秒、ISO、{@code yyyy-MM-dd HH:mm}、日期）。
 */
final class TimeFormat {

    private static final DateTimeFormatter DATE_TIME =
            DateTimeFormatter.ofPattern("MM-dd HH:mm").withZone(ZoneId.systemDefault());
    private static final DateTimeFormatter DATE_ONLY =
            DateTimeFormatter.ofPattern("yyyy-MM-dd").withZone(ZoneId.systemDefault());
    private static final DateTimeFormatter MONTH_DAY =
            DateTimeFormatter.ofPattern("MM-dd").withZone(ZoneId.systemDefault());

    /** 值本身不含年份/时区含义时，仅这些标签才把纯数字当作 epoch 时间。 */
    private static final String[] TIME_LABEL_WORDS = {
            "重置", "到期", "结束", "开始", "周期", "时间", "更新",
            "截止", "有效期", "生效", "日期", "下次", "过期"
    };

    /** 无年份的「MM-dd HH:mm」（GLM / MiniMax 明细里的既有格式）。 */
    private static final java.util.regex.Pattern NO_YEAR =
            java.util.regex.Pattern.compile("(\\d{2})-(\\d{2}) (\\d{2}):(\\d{2})(?::(\\d{2}))?");

    private TimeFormat() {
    }

    /**
     * 主界面明细值展示：可解析为时间点的值转为本地绝对时间。
     * 普通数值（如余额/配额原始值）不会因为刚好是 10~13 位数字而被误认为时间。
     */
    static String forDetail(String label, String value) {
        Parsed parsed = parse(value, Instant.now());
        if (parsed == null) {
            return value;
        }
        if (parsed.kind == Kind.DATE_ONLY) {
            return DATE_ONLY.format(parsed.instant);
        }
        if (parsed.kind == Kind.DATE_TIME) {
            return DATE_TIME.format(parsed.instant);
        }
        return isTimeLabel(label) ? DATE_TIME.format(parsed.instant) : value;
    }

    /** 悬浮球重置时间展示（自适应粒度）。 */
    static String relative(String raw) {
        return relative(raw, Instant.now());
    }

    /** 可注入当前时刻的 {@link #relative(String)}，便于单元测试。 */
    static String relative(String raw, Instant now) {
        if (raw == null || raw.isBlank()) {
            return raw;
        }
        Parsed parsed = parse(raw, now);
        if (parsed == null) {
            return raw;
        }
        if (parsed.kind == Kind.DATE_ONLY) {
            // 只有日期没有时刻：日期本身即全部信息，不做倒计时
            return MONTH_DAY.format(parsed.instant);
        }
        long seconds = java.time.Duration.between(now, parsed.instant).getSeconds();
        if (seconds >= 86_400) {
            return DATE_TIME.format(parsed.instant);
        }
        if (seconds >= 3_600) {
            long hours = seconds / 3_600;
            long minutes = seconds % 3_600 / 60;
            return minutes == 0 ? I18n.t("%d小时", hours) : I18n.t("%d小时%d分", hours, minutes);
        }
        if (seconds >= 60) {
            long minutes = seconds / 60;
            long rest = seconds % 60;
            return rest == 0 ? I18n.t("%d分", minutes) : I18n.t("%d分%d秒", minutes, rest);
        }
        return seconds > 0 ? I18n.t("%d秒", seconds) : I18n.t("已重置");
    }

    private static boolean isTimeLabel(String label) {
        if (label == null) {
            return false;
        }
        for (String word : TIME_LABEL_WORDS) {
            if (label.contains(word)) {
                return true;
            }
        }
        return false;
    }

    /** 解析时间：epoch 毫秒/秒、ISO（含/不含时区）、{@code yyyy-MM-dd HH:mm}、纯日期、{@code MM-dd HH:mm}；失败返回 null。 */
    private static Parsed parse(String raw, Instant now) {
        if (raw == null) {
            return null;
        }
        String s = raw.strip();
        if (s.isEmpty()) {
            return null;
        }
        try {
            if (s.matches("\\d{12,13}")) {
                return new Parsed(Instant.ofEpochMilli(Long.parseLong(s)), Kind.EPOCH);
            }
            if (s.matches("\\d{10}")) {
                return new Parsed(Instant.ofEpochSecond(Long.parseLong(s)), Kind.EPOCH);
            }
            if (s.matches("\\d{4}-\\d{2}-\\d{2}")) {
                LocalDate date = LocalDate.parse(s);
                return new Parsed(date.atStartOfDay(ZoneId.systemDefault()).toInstant(), Kind.DATE_ONLY);
            }
            java.util.regex.Matcher noYear = NO_YEAR.matcher(s);
            if (noYear.matches()) {
                return parseNoYear(noYear, now);
            }
            if (!s.matches("\\d{4}-\\d{2}-\\d{2}[T ].*")) {
                return null;
            }
            String iso = s.replace(' ', 'T');
            try {
                return new Parsed(Instant.parse(iso), Kind.DATE_TIME);
            } catch (DateTimeParseException ignored) {
                // 继续尝试带偏移 / 无偏移格式
            }
            try {
                return new Parsed(OffsetDateTime.parse(iso).toInstant(), Kind.DATE_TIME);
            } catch (DateTimeParseException ignored) {
                // 继续尝试无偏移格式（沿用历史约定按 UTC 解释）
            }
            return new Parsed(LocalDateTime.parse(iso).toInstant(ZoneOffset.UTC), Kind.DATE_TIME);
        } catch (RuntimeException ignored) {
            return null;
        }
    }

    /** 无年份时间：在当前年份的前后一年中取离 now 最近的一次（处理跨年重置）。 */
    private static Parsed parseNoYear(java.util.regex.Matcher m, Instant now) {
        int month = Integer.parseInt(m.group(1));
        int day = Integer.parseInt(m.group(2));
        int hour = Integer.parseInt(m.group(3));
        int minute = Integer.parseInt(m.group(4));
        int second = m.group(5) == null ? 0 : Integer.parseInt(m.group(5));
        ZoneId zone = ZoneId.systemDefault();
        int year = now.atZone(zone).getYear();
        Instant best = null;
        long bestDiff = Long.MAX_VALUE;
        for (int y = year - 1; y <= year + 1; y++) {
            try {
                Instant candidate = LocalDateTime.of(y, month, day, hour, minute, second)
                        .atZone(zone).toInstant();
                long diff = Math.abs(java.time.Duration.between(now, candidate).getSeconds());
                if (diff < bestDiff) {
                    bestDiff = diff;
                    best = candidate;
                }
            } catch (java.time.DateTimeException ignored) {
                // 无效日期（如非闰年 2 月 29 日）跳过
            }
        }
        return best == null ? null : new Parsed(best, Kind.LOCAL_NO_YEAR);
    }

    private enum Kind {
        EPOCH,
        DATE_ONLY,
        DATE_TIME,
        LOCAL_NO_YEAR
    }

    private record Parsed(Instant instant, Kind kind) {
    }
}
