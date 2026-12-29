package com.aibalance.model;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class QuotaHierarchyTest {

    private static QuotaWindowInfo w(String key, String label, double period, double raw,
                                      Double cap, boolean primary) {
        return new QuotaWindowInfo(key, label, period, raw, cap, null, primary);
    }

    private static BalanceSnapshot snapshot(QuotaWindowInfo... windows) {
        BalanceSnapshot.Builder b = BalanceSnapshot.ok(ProviderId.OPENCODE_GO, "a", "a")
                .label("5 小时窗口剩余").currency("%").percent(80.0);
        for (QuotaWindowInfo w : windows) {
            b.quotaWindow(w);
        }
        return b.build();
    }

    @Test
    void openCodeGoUsesCapWeightsInsteadOfRawPercentMinimum() {
        BalanceSnapshot s = snapshot(
                w("primary", "5 小时窗口", 300, 80, 2.0, true),
                w("detail|每周窗口", "每周窗口", 10080, 25, 5.0, false),
                w("detail|每月窗口", "每月窗口", 43200, 40, 10.0, false));

        Map<String, QuotaHierarchy.State> states = QuotaHierarchy.evaluate(s);
        QuotaHierarchy.State five = states.get("primary");
        QuotaHierarchy.State week = states.get("detail|每周窗口");
        QuotaHierarchy.State month = states.get("detail|每月窗口");

        // 2:5:10, normalized remaining 1.60 / 1.25 / 4.00 -> weekly bottleneck
        assertEquals(62.5, five.effectivePercent(), 1e-9);
        assertEquals(25.0, week.effectivePercent(), 1e-9);
        assertEquals(40.0, month.effectivePercent(), 1e-9);
        assertTrue(five.constrained());
        assertFalse(five.bottleneck());
        assertTrue(week.bottleneck());
        assertFalse(month.bottleneck());
        assertFalse(five.blocked());
    }

    @Test
    void monthlyExhaustionHardBlocksWeeklyAndFiveHour() {
        BalanceSnapshot s = snapshot(
                w("primary", "5 小时窗口", 300, 80, 2.0, true),
                w("detail|每周窗口", "每周窗口", 10080, 25, 5.0, false),
                w("detail|每月窗口", "每月窗口", 43200, 0, 10.0, false));

        Map<String, QuotaHierarchy.State> states = QuotaHierarchy.evaluate(s);
        assertTrue(states.get("primary").blocked());
        assertEquals(0.0, states.get("primary").effectivePercent(), 1e-9);
        assertTrue(states.get("detail|每周窗口").blocked());
        assertEquals(0.0, states.get("detail|每周窗口").effectivePercent(), 1e-9);
        assertTrue(states.get("detail|每月窗口").blocked());
        assertTrue(states.get("detail|每月窗口").bottleneck());
    }

    @Test
    void intermediateHierarchyLimitsDailyAndFiveHour() {
        // Illustrative caps 1:4:12:30; raw 90/40/5/50 -> weekly bottleneck.
        BalanceSnapshot s = snapshot(
                w("primary", "5 小时窗口", 300, 90, 1.0, true),
                w("detail|日窗口", "日窗口", 1440, 40, 4.0, false),
                w("detail|周窗口", "周窗口", 10080, 5, 12.0, false),
                w("detail|月窗口", "月窗口", 43200, 50, 30.0, false));

        Map<String, QuotaHierarchy.State> states = QuotaHierarchy.evaluate(s);
        assertEquals(60.0, states.get("primary").effectivePercent(), 1e-9);
        assertEquals(15.0, states.get("detail|日窗口").effectivePercent(), 1e-9);
        assertEquals(5.0, states.get("detail|周窗口").effectivePercent(), 1e-9);
        assertEquals(50.0, states.get("detail|月窗口").effectivePercent(), 1e-9);
        assertTrue(states.get("detail|周窗口").bottleneck());
        assertTrue(states.get("detail|日窗口").constrained());
    }

    @Test
    void unknownRatioDoesNotFabricateSmallWindowPercentageButStillHardBlocksAtZero() {
        BalanceSnapshot notBlocked = snapshot(
                w("primary", "5 小时窗口", 300, 60, null, true),
                w("detail|月总额度", "月总额度", 43200, 25, null, false));
        Map<String, QuotaHierarchy.State> a = QuotaHierarchy.evaluate(notBlocked);
        assertEquals(60.0, a.get("primary").effectivePercent(), 1e-9);
        assertFalse(a.get("primary").blocked());
        assertFalse(a.get("primary").bottleneck());

        BalanceSnapshot blocked = snapshot(
                w("primary", "5 小时窗口", 300, 60, null, true),
                w("detail|周窗口", "周窗口", 10080, 25, null, false),
                w("detail|月总额度", "月总额度", 43200, 0, null, false));
        Map<String, QuotaHierarchy.State> b = QuotaHierarchy.evaluate(blocked);
        assertEquals(0.0, b.get("primary").effectivePercent(), 1e-9);
        assertTrue(b.get("primary").blocked());
        assertTrue(b.get("detail|周窗口").blocked());
    }
}
