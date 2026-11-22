package com.aibalance.ui;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

import static org.junit.jupiter.api.Assertions.assertEquals;

class TimeFormatTest {

    private static final Instant NOW = Instant.parse("2026-11-22T05:00:00Z");
    private static final DateTimeFormatter CARD =
            DateTimeFormatter.ofPattern("MM-dd HH:mm").withZone(ZoneId.systemDefault());

    @Test
    void detailConvertsIsoToLocalAbsoluteTime() {
        assertEquals(CARD.format(Instant.parse("2026-11-23T00:00:00Z")),
                TimeFormat.forDetail("每周窗口重置", "2026-11-23T00:00:00.000Z"));
    }

    @Test
    void detailConvertsNoZoneTimeAsUtc() {
        // ModelStudio 的周期时间按 UTC 输出（yyyy-MM-dd HH:mm），主界面应转成本地时间
        assertEquals(CARD.format(Instant.parse("2026-11-23T08:00:00Z")),
                TimeFormat.forDetail("周期结束", "2026-11-23 08:00"));
    }

    @Test
    void detailKeepsDateOnly() {
        assertEquals("2026-12-01", TimeFormat.forDetail("套餐到期", "2026-12-01"));
    }

    @Test
    void detailDoesNotTreatPlainNumberAsTimeForNonTimeLabel() {
        assertEquals("1791720000000", TimeFormat.forDetail("配额原始值", "1791720000000"));
    }

    @Test
    void detailConvertsEpochForTimeLabel() {
        Instant target = Instant.ofEpochMilli(1791720000000L);
        assertEquals(CARD.format(target), TimeFormat.forDetail("额度到期", "1791720000000"));
    }

    @Test
    void detailLeavesAlreadyFormattedTextAlone() {
        assertEquals("11-23 08:00", TimeFormat.forDetail("周窗口重置", "11-23 08:00"));
        assertEquals("剩余 59.5%", TimeFormat.forDetail("5 小时窗口", "剩余 59.5%"));
    }

    @Test
    void relativeUsesDateForAtLeastOneDay() {
        Instant target = NOW.plusSeconds(5 * 86_400L);
        assertEquals(CARD.format(target),
                TimeFormat.relative("2026-11-27T05:00:00Z", NOW));
    }

    @Test
    void relativeUsesHoursBelowOneDay() {
        assertEquals("13小时25分", TimeFormat.relative("2026-11-22T18:25:00Z", NOW));
        assertEquals("2小时", TimeFormat.relative("2026-11-22T07:00:00Z", NOW));
    }

    @Test
    void relativeUsesMinutesAndSecondsBelowOneHour() {
        assertEquals("42分10秒", TimeFormat.relative("2026-11-22T05:42:10Z", NOW));
        assertEquals("8秒", TimeFormat.relative("2026-11-22T05:00:08Z", NOW));
    }

    @Test
    void relativeMarksExpired() {
        assertEquals("已重置", TimeFormat.relative("2026-11-22T04:59:55Z", NOW));
    }

    @Test
    void relativeHandlesDateOnly() {
        assertEquals("12-01", TimeFormat.relative("2026-12-01", NOW));
    }

    @Test
    void relativeHandlesMonthDayWithoutYear() {
        // GLM / MiniMax 明细里的「MM-dd HH:mm」也要能在悬浮球里自适应
        java.time.ZonedDateTime local = NOW.atZone(ZoneId.systemDefault());
        String raw = local.plusHours(5).withSecond(0).withNano(0)
                .format(DateTimeFormatter.ofPattern("MM-dd HH:mm"));
        long hours = java.time.Duration.between(NOW, local.plusHours(5)).getSeconds() / 3_600;
        assertEquals(hours + "小时", TimeFormat.relative(raw, NOW));
    }

    @Test
    void relativeHandlesEpochSeconds() {
        Instant target = NOW.plusSeconds(3_600);
        assertEquals("1小时", TimeFormat.relative(String.valueOf(target.getEpochSecond()), NOW));
    }
}
