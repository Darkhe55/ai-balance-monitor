package com.aibalance.ui;

import org.junit.jupiter.api.Test;

import java.util.LinkedHashSet;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DisplayEntriesDialogTest {

    private static final List<String> KEYS = List.of("QUOTA|窗口 A", "detail|周窗口", "detail|月总额度");

    @Test
    void defaultConfigChecksAllEntries() {
        // displayEntries == null：卡片默认展示全部，因此对话框也必须全部勾选
        assertEquals(new LinkedHashSet<>(KEYS),
                DisplayEntriesDialog.initialSelection(KEYS, null));
    }

    @Test
    void explicitEmptySelectionChecksNothing() {
        // 已保存空列表：明确全不选，不能被当成默认全部勾选
        assertTrue(DisplayEntriesDialog.initialSelection(KEYS, List.of()).isEmpty());
    }

    @Test
    void savedSubsetChecksOnlySavedEntries() {
        assertEquals(new LinkedHashSet<>(List.of("detail|月总额度")),
                DisplayEntriesDialog.initialSelection(KEYS, List.of("detail|月总额度")));
    }

    @Test
    void allUncheckedSavesNoVisibleKeysButKeepsEveryMode() {
        DisplayEntriesDialog.Result result = DisplayEntriesDialog.resultFor(List.of(
                new DisplayEntriesDialog.RowState("QUOTA|窗口 A", false, EntryFormat.MODE_BAR),
                new DisplayEntriesDialog.RowState("detail|周窗口", false, EntryFormat.MODE_TEXT)));

        assertTrue(result.keys().isEmpty(), "全部不勾选应保存为空列表，而不是回退为全部展示");
        assertEquals(EntryFormat.MODE_BAR, result.modes().get("QUOTA|窗口 A"));
        assertEquals(EntryFormat.MODE_TEXT, result.modes().get("detail|周窗口"));
    }

    @Test
    void uncheckedBarModeSurvivesSaveInsteadOfDegradingToText() {
        DisplayEntriesDialog.Result result = DisplayEntriesDialog.resultFor(List.of(
                new DisplayEntriesDialog.RowState("detail|周窗口", false, EntryFormat.MODE_BAR),
                new DisplayEntriesDialog.RowState("QUOTA|窗口 A", true, EntryFormat.MODE_TEXT)));

        assertEquals(List.of("QUOTA|窗口 A"), result.keys());
        assertEquals(EntryFormat.MODE_BAR, result.modes().get("detail|周窗口"),
                "未勾选条目的进度条形式也必须保存，不能退化回默认文字");
        assertEquals(EntryFormat.MODE_TEXT, result.modes().get("QUOTA|窗口 A"));
    }
}
