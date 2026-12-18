package com.aibalance.provider;

import com.aibalance.model.BalanceSnapshot;
import com.aibalance.model.ProviderId;
import com.fasterxml.jackson.databind.json.JsonMapper;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class KimiCodingProviderTest {

    private static final JsonMapper MAPPER = JsonMapper.builder().build();

    private static String detail(BalanceSnapshot snap, String label) {
        return snap.details().stream()
                .filter(d -> d.label().equals(label))
                .map(BalanceSnapshot.DetailLine::value)
                .findFirst().orElse(null);
    }

    @Test
    void parsesLegacyFlatFiveHourAndWeeklyWindows() throws Exception {
        String body = """
                {"limits": [{"duration": 300, "limit": "1000000", "used": "400000",
                             "remaining": "600000"}],
                 "usage": {"limit": "5000000", "used": "1200000", "remaining": "3800000"}}
                """;
        BalanceSnapshot snap = KimiCodingProvider.fromJson(
                "k1", "Kimi Code", MAPPER.readTree(body));

        assertEquals(BalanceSnapshot.Status.OK, snap.status());
        assertEquals(ProviderId.KIMI_CODING, snap.providerId());
        // 5 小时窗口：used/limit = 40% → 剩余 60%
        assertEquals(60.0, snap.primaryAmount(), 1e-9);
        assertEquals("%", snap.primaryCurrency());
        assertEquals("Kimi Code 会员额度", snap.primaryLabel());
        assertTrue(detail(snap, "5 小时窗口").contains("已用 40%"));
        assertTrue(detail(snap, "5 小时窗口").contains("剩余 60%"));
        assertTrue(detail(snap, "周窗口").contains("已用 24%"));
        assertTrue(detail(snap, "周窗口").contains("剩余 76%"));
    }

    @Test
    void numericAndRemainingFallback() throws Exception {
        String body = """
                {"limits": [{"duration": 300, "limit": 1000, "remaining": 250}],
                 "usage": {"limit": 4000, "used": 1000}}
                """;
        BalanceSnapshot snap = KimiCodingProvider.fromJson(
                "k2", "Kimi Code", MAPPER.readTree(body));

        assertEquals(BalanceSnapshot.Status.OK, snap.status());
        // remaining=250 → used=750 → 75% → 剩余 25%
        assertEquals(25.0, snap.primaryAmount(), 1e-9);
        // 周窗口 1000/4000 = 25%
        assertTrue(detail(snap, "周窗口").contains("剩余 75%"));
    }

    @Test
    void parsesNestedLimitsAndMonthlyUsageWithResetTimes() throws Exception {
        String body = """
                {"limits": [{"window": {"duration": 300, "timeUnit": "TIME_UNIT_MINUTE"},
                             "detail": {"limit": "100", "used": "57", "remaining": "43",
                                        "resetTime": "2026-09-23T04:08:05.435444Z"}}],
                 "usages": {
                   "limit_5h": {"used_ratio": 0.57, "reset_time": "2026-09-23T04:08:05.435444Z"},
                   "limit_month_total": {"used_ratio": 0.1559, "reset_time": "2026-12-01T00:00:00Z"},
                   "limit_month_code": {"used_ratio": 0, "reset_time": "2026-12-01T00:00:00Z"}
                 }}
                """;
        BalanceSnapshot snap = KimiCodingProvider.fromJson(
                "k3", "Kimi Code", MAPPER.readTree(body));

        assertEquals(BalanceSnapshot.Status.OK, snap.status());
        assertEquals("Kimi Code 会员额度", snap.primaryLabel());
        assertEquals(43.0, snap.primaryAmount(), 1e-9);
        assertEquals("5 小时窗口剩余 43%", snap.message());
        assertTrue(detail(snap, "5 小时窗口").contains("已用 57 / 100"));
        assertTrue(detail(snap, "5 小时窗口").contains("剩余 43%"));
        assertEquals("2026-09-23T04:08:05.435444Z", detail(snap, "5 小时窗口重置"));

        assertTrue(detail(snap, "月总额度").contains("已用 15.6%"));
        assertTrue(detail(snap, "月总额度").contains("剩余 84.4%"));
        assertEquals("2026-12-01T00:00:00Z", detail(snap, "月总额度重置"));
        assertTrue(detail(snap, "月 Code 额度").contains("剩余 100.0%"));
        assertEquals("2026-12-01T00:00:00Z", detail(snap, "月 Code 额度重置"));
        assertNull(detail(snap, "周窗口"), "新会员没有周窗口");
    }

    @Test
    void usagesOnlySupportsRatioAndLegacyWeeklyKeys() throws Exception {
        String body = """
                {"usages": {
                   "limit_5h": {"used_ratio": 0.4, "reset_time": "2026-09-23T04:08:05Z"},
                   "limit_week": {"used_ratio": 0.25,
                                  "reset_time": "2026-09-26T00:00:00Z"},
                   "limit_month_total": {"used_ratio": 0.5,
                                         "reset_time": "2026-12-01T00:00:00Z"}
                 }}
                """;
        BalanceSnapshot snap = KimiCodingProvider.fromJson(
                "k4", "Kimi Code", MAPPER.readTree(body));

        assertEquals(BalanceSnapshot.Status.OK, snap.status());
        assertEquals(60.0, snap.primaryAmount(), 1e-9);
        assertEquals("5 小时窗口剩余 60%", snap.message());
        assertTrue(detail(snap, "5 小时窗口").contains("已用 40.0%"));
        assertTrue(detail(snap, "5 小时窗口").contains("剩余 60.0%"));
        assertEquals("2026-09-23T04:08:05Z", detail(snap, "5 小时窗口重置"));
        assertTrue(detail(snap, "周窗口").contains("剩余 75.0%"));
        assertEquals("2026-09-26T00:00:00Z", detail(snap, "周窗口重置"));
        assertTrue(detail(snap, "月总额度").contains("剩余 50.0%"));
    }

    @Test
    void monthlyTotalCanBeThePrimaryWindowWhenFiveHourIsMissing() throws Exception {
        String body = """
                {"usages": {"limit_month_total": {"used_ratio": 0.25,
                                                   "reset_time": "2026-12-01T00:00:00Z"}}}
                """;
        BalanceSnapshot snap = KimiCodingProvider.fromJson(
                "k5", "Kimi Code", MAPPER.readTree(body));

        assertEquals(BalanceSnapshot.Status.OK, snap.status());
        assertEquals(75.0, snap.primaryAmount(), 1e-9);
        assertEquals("月总额度剩余 75%", snap.message());
        assertNotNull(detail(snap, "月总额度"));
        assertEquals("2026-12-01T00:00:00Z", detail(snap, "月总额度重置"));
    }

    @Test
    void noWindowsReportsError() throws Exception {
        BalanceSnapshot snap = KimiCodingProvider.fromJson(
                "k6", "Kimi Code", MAPPER.readTree("{\"code\": 401, \"msg\": \"auth fail\"}"));
        assertEquals(BalanceSnapshot.Status.ERROR, snap.status());
    }
}
