package com.aibalance.ui;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class QuotaBarViewTest {

    @Test
    void healthyWindowDoesNotGetBottleneckWarning() {
        // 96% 的主窗口即使换算后仍是全局最小值，也不能被标成黄色/菱形瓶颈。
        assertFalse(QuotaBarView.showBottleneckMark(96.0, true));
        assertFalse(QuotaBarView.showBottleneckMark(59.5, true));
        assertTrue(QuotaBarView.showBottleneckMark(25.0, true));
        assertFalse(QuotaBarView.showBottleneckMark(25.0, false));
    }
}
