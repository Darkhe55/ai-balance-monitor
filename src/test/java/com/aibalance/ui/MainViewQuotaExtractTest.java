package com.aibalance.ui;

import com.aibalance.model.BalanceSnapshot;
import com.aibalance.model.ProviderId;
import com.aibalance.model.QuotaWindowInfo;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MainViewQuotaExtractTest {

    /** 未来重置时间（MM-dd HH:mm）：避免固定日期变成过去后触发「已重置」。 */
    private static final String FIVE_RESET = inDays(2);
    private static final String WEEK_RESET = inDays(3);
    private static final String GLM_FIVE_RESET = inDays(2);
    private static final String GLM_WEEK_RESET = inDays(3);

    private static String inDays(int days) {
        return java.time.LocalDateTime.now().plusDays(days)
                .withSecond(0).withNano(0)
                .format(java.time.format.DateTimeFormatter.ofPattern("MM-dd HH:mm"));
    }

    /** MiniMax 套餐真实明细结构（5 小时窗口/周窗口/模型行 + 各自重置行）。 */
    private static BalanceSnapshot miniMaxSnapshot() {
        return BalanceSnapshot.ok(ProviderId.MINIMAX, "m1", "mmx")
                .label("Token Plan 额度").currency("%")
                .amount(100.0).percent(100.0)
                .message("5 小时窗口剩余 100%")
                .detail("5 小时窗口", "已用 0% · 剩余 100%")
                .detail("5 小时重置", FIVE_RESET)
                .detail("周窗口", "已用 99% · 剩余 1%")
                .detail("周窗口重置", WEEK_RESET)
                .detail("模型 general", "5h 剩余 100% · 周剩余 1%")
                .detail("计量口径", "Token Plan 订阅额度（现金余额需控制台查看）")
                .build();
    }

    @Test
    void extractsAllQuotaWindows() {
        List<FloatingBallView.QuotaRow> qs = MainView.extractQuotaRows(miniMaxSnapshot(), null, null);
        assertEquals(3, qs.size(), "应提取 5小时窗口/周窗口/模型 三个配额行");
    }

    @Test
    void fiveHourWindowPercentAndReset() {
        List<FloatingBallView.QuotaRow> qs = MainView.extractQuotaRows(miniMaxSnapshot(), null, null);
        FloatingBallView.QuotaRow five = qs.get(0);
        assertEquals("5 小时窗口", five.label());
        assertEquals(100.0, five.percent(), 1e-9);
        assertEquals(FIVE_RESET, five.resetTime());
    }

    @Test
    void weeklyWindowPercentAndReset() {
        List<FloatingBallView.QuotaRow> qs = MainView.extractQuotaRows(miniMaxSnapshot(), null, null);
        FloatingBallView.QuotaRow weekly = qs.get(1);
        assertEquals("周窗口", weekly.label());
        assertEquals(1.0, weekly.percent(), 1e-9);
        assertEquals(WEEK_RESET, weekly.resetTime());
    }

    @Test
    void embeddedGlmResetIsSplitOutOfLabel() {
        // GLM 把重置时间写在标签里：悬浮球应拆出独立重置列，并去掉标签中的时间避免被截断
        BalanceSnapshot s = BalanceSnapshot.ok(ProviderId.GLM, "g1", "glm")
                .label("Coding Plan 额度").currency("%")
                .amount(50.0).percent(50.0)
                .message("ok")
                .detail("5 小时窗口（重置 " + GLM_FIVE_RESET + "）", "剩余 23800000.00 · 已用 40%")
                .detail("周窗口（重置 " + GLM_WEEK_RESET + "）", "已用 52% · 剩余 48%")
                .build();
        List<FloatingBallView.QuotaRow> qs = MainView.extractQuotaRows(s, null, null);
        assertEquals(2, qs.size());
        assertEquals("5 小时窗口", qs.get(0).label());
        assertEquals(GLM_FIVE_RESET, qs.get(0).resetTime());
        assertEquals("周窗口", qs.get(1).label());
        assertEquals(GLM_WEEK_RESET, qs.get(1).resetTime());
        assertEquals(48.0, qs.get(1).percent(), 1e-9);
    }

    @Test
    void modelRowPercentWithoutReset() {
        List<FloatingBallView.QuotaRow> qs = MainView.extractQuotaRows(miniMaxSnapshot(), null, null);
        FloatingBallView.QuotaRow model = qs.get(2);
        assertTrue(model.label().startsWith("模型"));
        assertEquals(100.0, model.percent(), 1e-9);
        assertNull(model.resetTime());
    }

    @Test
    void epochMillisResetFarShowsDate() {
        java.time.Instant target = java.time.Instant.now().plus(java.time.Duration.ofDays(5));
        BalanceSnapshot s = BalanceSnapshot.ok(ProviderId.MINIMAX, "m2", "mmx")
                .label("Token Plan 额度").currency("%")
                .amount(100.0).percent(100.0)
                .message("ok")
                .detail("5 小时窗口", "已用 0% · 剩余 100%")
                .detail("5 小时重置", String.valueOf(target.toEpochMilli()))
                .build();
        List<FloatingBallView.QuotaRow> qs = MainView.extractQuotaRows(s, null, null);
        assertEquals(1, qs.size());
        // 剩余超过一天：从日期开始展示（MM-dd HH:mm），而不是只显示 HH:mm
        assertEquals(java.time.format.DateTimeFormatter.ofPattern("MM-dd HH:mm")
                        .withZone(java.time.ZoneId.systemDefault()).format(target),
                qs.get(0).resetTime());
    }

    @Test
    void isoResetFromOpenCodeShowsDate() {
        // OpenCode Go 的周/月窗口 resetsAt 为 ISO 时间；悬浮球必须先显示日期而不是只有时分
        java.time.Instant target = java.time.Instant.now().plus(java.time.Duration.ofDays(10));
        BalanceSnapshot s = BalanceSnapshot.ok(ProviderId.OPENCODE_GO, "oc", "opencode")
                .label("5 小时窗口剩余").currency("%")
                .amount(80.0).percent(80.0)
                .message("ok")
                .detail("每周窗口", "剩余 88.0%")
                .detail("每周窗口重置", target.toString())
                .build();
        List<FloatingBallView.QuotaRow> qs = MainView.extractQuotaRows(s, null, null);
        assertEquals(1, qs.size());
        assertEquals(java.time.format.DateTimeFormatter.ofPattern("MM-dd HH:mm")
                        .withZone(java.time.ZoneId.systemDefault()).format(target),
                qs.get(0).resetTime());
    }

    @Test
    void resetBelowOneDayShowsHoursThenMinutes() {
        java.time.Instant now = java.time.Instant.parse("2026-11-22T05:00:00Z");
        assertEquals("13小时25分",
                MainView.formatResetTime(now.plus(java.time.Duration.ofHours(13).plusMinutes(25)).toString(), now));
        assertEquals("2小时",
                MainView.formatResetTime(now.plus(java.time.Duration.ofHours(2)).toString(), now));
    }

    @Test
    void resetBelowOneHourShowsMinutesThenSeconds() {
        java.time.Instant now = java.time.Instant.parse("2026-11-22T05:00:00Z");
        assertEquals("42分10秒",
                MainView.formatResetTime(now.plus(java.time.Duration.ofMinutes(42).plusSeconds(10)).toString(), now));
        assertEquals("8秒",
                MainView.formatResetTime(now.plus(java.time.Duration.ofSeconds(8)).toString(), now));
    }

    @Test
    void expiredResetShowsReset() {
        java.time.Instant now = java.time.Instant.parse("2026-11-22T05:00:00Z");
        assertEquals("已重置",
                MainView.formatResetTime(now.minusSeconds(5).toString(), now));
    }

    @Test
    void unparseableResetTextPassesThrough() {
        assertEquals("待定", MainView.formatResetTime("待定"));
    }

    @Test
    void nullSnapshotYieldsEmpty() {
        assertTrue(MainView.extractQuotaRows(null, null, null).isEmpty());
    }

    @Test
    void extractsKimiMonthlyQuotaRowsWithResetTimes() {
        java.time.Instant target = java.time.Instant.now().plus(java.time.Duration.ofDays(5));
        BalanceSnapshot s = BalanceSnapshot.ok(ProviderId.KIMI_CODING, "k1", "kimi")
                .label("5 小时窗口剩余").currency("%")
                .amount(60.0).percent(60.0)
                .detail("5 小时重置", target.toString())
                .detail("月总额度", "已用 15% · 剩余 85%")
                .detail("月总额度重置", target.toString())
                .detail("月 Code 额度", "已用 0% · 剩余 100%")
                .detail("月 Code 额度重置", target.toString())
                .build();

        List<FloatingBallView.QuotaRow> qs = MainView.extractQuotaRows(s, null, null);
        // 5 小时是主进度条，不再生成第二个额度子行；只提取月总额度/月 Code 子行。
        assertEquals(2, qs.size());
        assertEquals("月总额度", qs.get(0).label());
        assertEquals(85.0, qs.get(0).percent(), 1e-9);
        assertTrue(qs.get(0).resetTime() != null);
        assertEquals("月 Code 额度", qs.get(1).label());
        assertEquals(100.0, qs.get(1).percent(), 1e-9);
        assertTrue(qs.get(1).resetTime() != null);
        assertTrue(qs.stream().noneMatch(r -> r.label().contains("5 小时")));
    }

    @Test
    void displayEntriesFiltersQuotaRows() {
        // 只勾选周窗口（与主卡片一致）：悬浮球仅提取该行
        List<String> entries = List.of("detail|周窗口", "detail|周窗口重置");
        List<FloatingBallView.QuotaRow> qs = MainView.extractQuotaRows(miniMaxSnapshot(), entries, null);
        assertEquals(1, qs.size());
        assertEquals("周窗口", qs.get(0).label());
        assertEquals(1.0, qs.get(0).percent(), 1e-9);
    }

    @Test
    void emptyDisplayEntriesHidesAllQuotaRowsFromBall() {
        // 用户明确全部取消勾选：悬浮球也不能回退显示所有额度行
        assertTrue(MainView.extractQuotaRows(miniMaxSnapshot(), List.of(), null).isEmpty());
    }

    @Test
    void extractQuotaRowsCarriesHierarchyStateToBallRows() {
        BalanceSnapshot s = BalanceSnapshot.ok(ProviderId.OPENCODE_GO, "oc", "opencode")
                .label("5 小时窗口剩余").currency("%").amount(80.0).percent(80.0)
                .detail("每周窗口", "剩余 25%")
                .detail("月总额度", "剩余 4%")
                .quotaWindow(new QuotaWindowInfo("primary", "5 小时窗口", 300, 80, 2.0, null, true))
                .quotaWindow(new QuotaWindowInfo("detail|每周窗口", "每周窗口", 10080, 25, 5.0, null, false))
                .quotaWindow(new QuotaWindowInfo("detail|月总额度", "月总额度", 43200, 4, 10.0, null, false))
                .build();

        List<FloatingBallView.QuotaRow> qs = MainView.extractQuotaRows(s, null, null);
        assertEquals(2, qs.size());
        assertEquals(25.0, qs.get(0).percent(), 1e-9);
        assertEquals(8.0, qs.get(0).effectivePercent(), 1e-9);
        assertTrue(qs.get(0).effectivePercent() < qs.get(0).percent());
        assertTrue(qs.get(1).bottleneck());
    }

    @Test
    void textModeExcludesQuotaRowFromBall() {
        // 把周窗口设为文字形式：悬浮球不生成该进度条行，但 5小时/模型 行保留
        java.util.Map<String, String> modes = java.util.Map.of("detail|周窗口", "TEXT");
        List<FloatingBallView.QuotaRow> qs = MainView.extractQuotaRows(miniMaxSnapshot(), null, modes);
        assertEquals(2, qs.size());
        assertTrue(qs.stream().noneMatch(r -> r.label().equals("周窗口")));
    }
}
