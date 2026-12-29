package com.aibalance.provider;

import com.aibalance.model.BalanceSnapshot;
import com.aibalance.model.ProviderCapability;
import com.aibalance.model.ProviderId;
import com.aibalance.model.QuotaHierarchy;
import com.fasterxml.jackson.databind.json.JsonMapper;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OpenCodeGoProviderTest {

    private static final JsonMapper MAPPER = JsonMapper.builder().build();

    @Test
    void parsesOfficialUsageWindows() throws Exception {
        String body = """
                {
                  "usage": {
                    "rolling": { "status": "ok", "percent": 23.4, "resetsAt": "2026-10-13T08:00:00.000Z" },
                    "weekly":  { "status": "ok", "percent": 12.0, "resetsAt": "2026-10-19T08:00:00.000Z" },
                    "monthly": { "status": "ok", "percent": 8.5,  "resetsAt": "2026-11-01T08:00:00.000Z" }
                  }
                }
                """;
        BalanceSnapshot snap = OpenCodeGoProvider.parseUsage(
                ProviderId.OPENCODE_GO, "a1", "Go", MAPPER.readTree(body).get("usage"));
        assertEquals(BalanceSnapshot.Status.OK, snap.status());
        // 主展示 = 最近窗口（rolling）剩余比例 100 - 23.4
        assertEquals(76.6, snap.primaryAmount(), 1e-9);
        assertEquals(76.6, snap.percent(), 1e-9);
        assertEquals("5 小时窗口剩余", snap.primaryLabel());
        assertEquals(3, snap.quotaWindows().size());
        assertEquals(2.0, snap.quotaWindows().get(0).capWeight());
        assertEquals(5.0, snap.quotaWindows().get(1).capWeight());
        assertEquals(10.0, snap.quotaWindows().get(2).capWeight());
        assertEquals(76.6, QuotaHierarchy.evaluate(snap).get("primary").effectivePercent(), 1e-9);
        // 最近窗口已作为主进度条展示，不再重复生成 metric 与明细
        assertNull(snap.metricOf(ProviderCapability.QUOTA));
        assertTrue(snap.details().stream().noneMatch(d -> d.label().contains("5小时窗口")));
        // 主窗口重置时间排在明细第一行，默认紧贴主进度条下方
        assertEquals("5 小时重置", snap.details().get(0).label());
        assertEquals("2026-10-13T08:00:00.000Z", snap.details().get(0).value());
        assertTrue(snap.details().stream().anyMatch(d -> d.label().equals("每周窗口")
                && d.value().equals("剩余 88.0%")));
        assertTrue(snap.details().stream().anyMatch(d -> d.label().equals("每月窗口")
                && d.value().equals("剩余 91.5%")));
        // 周/月窗口重置时间明细仍在
        assertTrue(snap.details().stream().anyMatch(d -> d.label().equals("每周窗口重置")));
    }

    @Test
    void weeklyBecomesThePrimaryWindowWhenRollingIsMissing() throws Exception {
        String body = """
                {"usage": {
                  "weekly":  { "percent": 12.0, "resetsAt": "2026-10-19T08:00:00.000Z" },
                  "monthly": { "percent": 8.5,  "resetsAt": "2026-11-01T08:00:00.000Z" }
                }}
                """;
        BalanceSnapshot snap = OpenCodeGoProvider.parseUsage(
                ProviderId.OPENCODE_GO, "a2", "Go", MAPPER.readTree(body).get("usage"));

        assertEquals(BalanceSnapshot.Status.OK, snap.status());
        assertEquals(88.0, snap.primaryAmount(), 1e-9);
        assertEquals(88.0, snap.percent(), 1e-9);
        assertEquals("每周窗口剩余", snap.primaryLabel());
        // 主窗口（周）不再重复生成额度明细，只留下重置时间；月窗口仍作为可配置明细保留
        assertEquals("每周窗口重置", snap.details().get(0).label());
        assertTrue(snap.details().stream().noneMatch(d -> d.label().equals("每周窗口")));
        assertTrue(snap.details().stream().anyMatch(d -> d.label().equals("每月窗口")
                && d.value().equals("剩余 91.5%")));
    }

    @Test
    void monthlyBecomesThePrimaryWindowWhenNoShorterWindowExists() throws Exception {
        String body = """
                {"usage": {
                  "monthly": { "percent": 8.5, "resetsAt": "2026-11-01T08:00:00.000Z" }
                }}
                """;
        BalanceSnapshot snap = OpenCodeGoProvider.parseUsage(
                ProviderId.OPENCODE_GO, "a3", "Go", MAPPER.readTree(body).get("usage"));

        assertEquals(BalanceSnapshot.Status.OK, snap.status());
        assertEquals(91.5, snap.primaryAmount(), 1e-9);
        assertEquals("每月窗口剩余", snap.primaryLabel());
        assertEquals(1, snap.details().size());
        assertEquals("每月窗口重置", snap.details().get(0).label());
    }

    @Test
    void missingUsageReturnsError() throws Exception {
        BalanceSnapshot snap = OpenCodeGoProvider.parseUsage(
                ProviderId.OPENCODE_GO, "a1", "Go", MAPPER.readTree("{}"));
        assertEquals(BalanceSnapshot.Status.ERROR, snap.status());
    }

    @Test
    void emptyUsageReturnsError() throws Exception {
        BalanceSnapshot snap = OpenCodeGoProvider.parseUsage(
                ProviderId.OPENCODE_GO, "a1", "Go", MAPPER.readTree("{\"usage\":{}}"));
        assertEquals(BalanceSnapshot.Status.ERROR, snap.status());
    }
}
