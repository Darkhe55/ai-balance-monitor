package com.aibalance.ui;

import com.aibalance.i18n.I18n;
import com.aibalance.model.AccountConfig;
import com.aibalance.model.BalanceSnapshot;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Cursor;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.stage.Window;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 展示条目配置对话框：基于账户最近一次快照的真实数据列出可展示条目
 * （能力区块每个一行，如 MiniMax 的每个套餐窗口、OpenAI 的费用/用量/上限；
 * 明细行每个一行，如阿里百炼的每个模型配额），按能力/明细分组展示；
 * 勾选要在卡片展示的内容，并为每个条目选择展示形式（进度条/文字）。
 * 条目数较少时可用上下按钮调整显示顺序。
 * 入口：账户卡片 ⋯ 菜单 →「展示条目」。
 * 保存结果写回 AccountConfig.displayEntries（可见 key 列表）与 entryModes（key → 展示形式）。
 */
final class DisplayEntriesDialog {

    /** 超过该数量时隐藏排序按钮（数百条目的厂商只做勾选，不做手调顺序）。 */
    private static final int MAX_SORTABLE = 12;

    /** 明细行分组的显示名与色点颜色（非能力区块）。 */
    private static final String DETAIL_GROUP_TITLE = "明细";
    private static final String DETAIL_GROUP_COLOR = "#8A8F9E";

    /** 保存结果：可见条目 key 列表（仅勾选项）+ 所有条目的展示形式（BAR/TEXT，未勾选也保存）。 */
    record Result(List<String> keys, Map<String, String> modes) {
    }

    /** 一行可勾选条目的数据。 */
    private record Entry(String key, String label, String value, String group, String color,
                         boolean isMetric, boolean barCapable) {
    }

    /** 一行可勾选条目 + 其勾选框与形式下拉框（两者状态在行间持久）。 */
    private record Row(String key, CheckBox check, ComboBox<String> modeBox) {
    }

    private DisplayEntriesDialog() {
    }

    /**
     * 初始勾选集合：未配置过（null）表示默认全部展示，因此全部条目都勾选；
     * 明确保存过的列表（包括空列表）只勾选其中仍存在的条目，空列表即全部不勾选。
     */
    static java.util.Set<String> initialSelection(List<String> entryKeys, List<String> savedOrder) {
        if (savedOrder == null) {
            return new java.util.LinkedHashSet<>(entryKeys == null ? List.of() : entryKeys);
        }
        return new java.util.LinkedHashSet<>(savedOrder);
    }

    /** 保存时的纯数据状态（不依赖 JavaFX 控件，便于单元测试）。 */
    record RowState(String key, boolean selected, String mode) {
    }

    /**
     * 构造保存结果：keys 只包含勾选项；modes 总是保存所有条目的形式（包括未勾选），
     * 否则未勾选条目重新打开或以后重新勾选时会丢失进度条/文字选择。
     */
    static Result resultFor(List<RowState> states) {
        List<String> visible = new ArrayList<>();
        Map<String, String> modes = new LinkedHashMap<>();
        if (states != null) {
            for (RowState state : states) {
                if (state == null || state.key() == null) {
                    continue;
                }
                if (state.selected()) {
                    visible.add(state.key());
                }
                String mode = EntryFormat.MODE_BAR.equals(state.mode())
                        ? EntryFormat.MODE_BAR : EntryFormat.MODE_TEXT;
                modes.put(state.key(), mode);
            }
        }
        return new Result(visible, modes);
    }

    /** 打开对话框；返回用户保存的有序条目 key 列表（仅勾选项）与形式映射，取消返回 empty。 */
    static Optional<Result> show(Window owner, AccountConfig account,
                                 BalanceSnapshot snapshot, boolean light) {
        Dialog<Result> dialog = buildDialog(owner, account, snapshot, light);
        return dialog == null ? Optional.empty() : dialog.showAndWait();
    }

    /** 非阻塞打开（供无头快照验证钩子使用）；快照无可配置条目时返回 null。 */
    static Dialog<Result> showNonBlocking(Window owner, AccountConfig account,
                                          BalanceSnapshot snapshot, boolean light) {
        Dialog<Result> dialog = buildDialog(owner, account, snapshot, light);
        if (dialog != null) {
            dialog.show();
        }
        return dialog;
    }

    private static Dialog<Result> buildDialog(Window owner, AccountConfig account,
                                              BalanceSnapshot snapshot, boolean light) {
        Dialog<Result> dialog = new Dialog<>();
        dialog.initOwner(owner);
        dialog.setTitle(I18n.t("展示条目 · %s", account.getProviderId().getDisplayName()));
        dialog.getDialogPane().getStylesheets().add(
                SettingsDialog.class.getResource("/com/aibalance/ui/app.css").toExternalForm());
        if (light) {
            dialog.getDialogPane().getStylesheets().add(
                    SettingsDialog.class.getResource("/com/aibalance/ui/theme-light.css").toExternalForm());
        }
        dialog.getDialogPane().getStyleClass().add("picker-pane");

        ButtonType saveType = new ButtonType(I18n.t("保存"), ButtonBar.ButtonData.OK_DONE);
        ButtonType cancelType = new ButtonType(I18n.t("取消"), ButtonBar.ButtonData.CANCEL_CLOSE);
        dialog.getDialogPane().getButtonTypes().addAll(saveType, cancelType);

        // 组装条目：能力区块（metrics）在前，明细行（details）在后，均来自最近一次快照
        List<Entry> entries = new ArrayList<>();
        if (snapshot != null) {
            for (BalanceSnapshot.MetricBlock m : snapshot.metrics()) {
                entries.add(new Entry(m.key(), m.label(), formatMetricValue(m),
                        m.capability().getLabel(), m.capability().getColor(),
                        true, m.percent() != null));
            }
            for (BalanceSnapshot.DetailLine d : snapshot.details()) {
                entries.add(new Entry(d.key(), d.label(), d.value(), I18n.t(DETAIL_GROUP_TITLE), DETAIL_GROUP_COLOR,
                        false, EntryFormat.canRenderBar(d.value())));
            }
        }
        if (entries.isEmpty()) {
            dialog.setHeaderText(I18n.t("暂无条目数据"));
            VBox empty = new VBox(8);
            empty.setPadding(new Insets(14, 10, 10, 10));
            Label msg = new Label(I18n.t("该账户尚未获取到可配置的数据条目。请先在账户卡片上点击「立即刷新」获取数据，再打开「展示条目」进行配置。"));
            msg.getStyleClass().add("form-hint");
            msg.setWrapText(true);
            empty.getChildren().add(msg);
            dialog.getDialogPane().setContent(empty);
            Button saveBtn = (Button) dialog.getDialogPane().lookupButton(saveType);
            saveBtn.setDisable(true);
            saveBtn.getStyleClass().add("button-primary");
            Button cancelBtn = (Button) dialog.getDialogPane().lookupButton(cancelType);
            cancelBtn.getStyleClass().add("button-ghost");
            return dialog;
        }

        dialog.setHeaderText(I18n.t("勾选要在账户卡片展示的内容；每行可选择「进度条」或「文字」形式（条目来自该账户最近一次查询结果）"));

        // 未配置（null）时默认全部展示 → 全部勾选；空列表是明确的“全不选”
        List<String> savedOrder = account.getDisplayEntries();
        java.util.Set<String> saved = initialSelection(
                entries.stream().map(Entry::key).toList(), savedOrder);
        boolean sortable = entries.size() <= MAX_SORTABLE;

        // 有序条目行（key → 勾选框 + 形式下拉）；勾选/形式状态持久，交换顺序由 swap 回调驱动
        List<Row> rows = new ArrayList<>();
        for (Entry e : entries) {
            CheckBox cb = new CheckBox();
            cb.setSelected(saved.contains(e.key()));
            cb.setTooltip(new Tooltip(I18n.t("勾选后在卡片展示「%s」", I18n.t(e.label()))));
            ComboBox<String> modeBox = buildModeBox(e, account);
            rows.add(new Row(e.key(), cb, modeBox));
        }

        // 分组顺序：按首次出现（能力区块在前、明细组在后）
        List<String> groupOrder = new ArrayList<>();
        Map<String, String> groupColor = new LinkedHashMap<>();
        for (Entry e : entries) {
            if (!groupOrder.contains(e.group())) {
                groupOrder.add(e.group());
                groupColor.put(e.group(), e.color());
            }
        }

        VBox body = new VBox(4);
        body.getStyleClass().add("display-entries");

        // 交换并重建（勾选/形式状态在 rows 中持久）；AtomicReference 持有自引用 lambda 规避"可能未初始化"
        java.util.concurrent.atomic.AtomicReference<java.util.function.BiConsumer<Integer, Integer>> swapRef =
                new java.util.concurrent.atomic.AtomicReference<>();
        swapRef.set((i, j) -> {
            if (i < 0 || j < 0 || i >= rows.size() || j >= rows.size() || i == j) {
                return;
            }
            Row tmp = rows.get(i);
            rows.set(i, rows.get(j));
            rows.set(j, tmp);
            rebuildBody(body, entries, groupOrder, groupColor, rows, sortable, swapRef.get());
        });

        rebuildBody(body, entries, groupOrder, groupColor, rows, sortable, swapRef.get());

        ScrollPane scroll = new ScrollPane(body);
        scroll.setFitToWidth(true);
        scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        scroll.setVbarPolicy(ScrollPane.ScrollBarPolicy.AS_NEEDED);
        scroll.getStyleClass().add("dialog-scroll");
        dialog.getDialogPane().setContent(scroll);
        // 视口高度跟随内容（上限受屏幕高度约束）：条目少时完整显示，条目多时在框内滚动
        DialogFit.fit(scroll, body);
        dialog.getDialogPane().setPrefWidth(640);
        dialog.getDialogPane().setMinWidth(520);
        dialog.getDialogPane().setMaxWidth(760);

        Button saveBtn = (Button) dialog.getDialogPane().lookupButton(saveType);
        saveBtn.getStyleClass().add("button-primary");
        Button cancelBtn = (Button) dialog.getDialogPane().lookupButton(cancelType);
        cancelBtn.getStyleClass().add("button-ghost");

        dialog.setResultConverter(bt -> {
            if (bt != saveType) {
                return null;
            }
            List<RowState> states = new ArrayList<>();
            for (Row r : rows) {
                // 形式选择与勾选状态独立：未勾选的行也保存 BAR/TEXT，避免退回默认文字
                String mode = barModeLabel().equals(r.modeBox().getValue())
                        ? EntryFormat.MODE_BAR : EntryFormat.MODE_TEXT;
                states.add(new RowState(r.key(), r.check().isSelected(), mode));
            }
            return resultFor(states);
        });
        return dialog;
    }

    /** 形式下拉框的「进度条」选项文案（运行时按当前语言取值）。 */
    private static String barModeLabel() {
        return I18n.t("进度条");
    }

    /** 形式下拉框的「文字」选项文案（运行时按当前语言取值）。 */
    private static String textModeLabel() {
        return I18n.t("文字");
    }

    /** 构建某条目的形式下拉框：进度条/文字；不可作进度条的条目禁用进度条选项。 */
    private static ComboBox<String> buildModeBox(Entry e, AccountConfig account) {
        ComboBox<String> box = new ComboBox<>();
        box.getItems().addAll(barModeLabel(), textModeLabel());
        // 紧凑下拉：默认内边距会把「进度条」压成「进…」，收紧内边距并留足文字宽度
        box.getStyleClass().add("entry-mode-box");
        box.setMaxWidth(96);
        box.setPrefWidth(96);
        // 默认形式：已配置则按配置；否则 metric 且可作进度条默认进度条，其余默认文字
        String savedMode = account.entryMode(e.key());
        String selected = textModeLabel();
        if (savedMode != null) {
            selected = EntryFormat.MODE_BAR.equals(savedMode) ? barModeLabel() : textModeLabel();
        } else if (e.isMetric() && e.barCapable()) {
            selected = barModeLabel();
        }
        box.setValue(selected);
        if (!e.barCapable()) {
            box.getItems().remove(barModeLabel());
            box.setValue(textModeLabel());
            box.setDisable(true);
            box.setTooltip(new Tooltip(I18n.t("该条目无百分比数据，仅支持文字形式")));
        } else {
            box.setTooltip(new Tooltip(I18n.t("进度条：以进度条显示剩余比例；文字：仅显示数值")));
        }
        return box;
    }

    /** 重建列表：提示 + 分组头 + 条目行（行复用 rows 中的勾选框与形式下拉，保留用户状态）。 */
    private static void rebuildBody(VBox body,
                                    List<Entry> entries,
                                    List<String> groupOrder,
                                    Map<String, String> groupColor,
                                    List<Row> rows,
                                    boolean sortable,
                                    java.util.function.BiConsumer<Integer, Integer> swapAndRebuild) {
        body.getChildren().clear();
        Label hint = new Label(sortable ? I18n.t("提示：取消勾选的条目不会显示在卡片上；上移/下移改变展示顺序。") : I18n.t("提示：取消勾选的条目不会显示在卡片上。"));
        hint.getStyleClass().add("form-hint");
        hint.setWrapText(true);
        body.getChildren().add(hint);

        for (String group : groupOrder) {
            // 分组头：色点 + 组名 + 条目数
            List<Entry> items = new ArrayList<>();
            for (Entry e : entries) {
                if (e.group().equals(group)) {
                    items.add(e);
                }
            }
            HBox head = new HBox(7);
            head.setAlignment(Pos.CENTER_LEFT);
            head.setPadding(new Insets(8, 4, 2, 4));
            Region dot = new Region();
            dot.getStyleClass().add("metric-dot");
            dot.setStyle("-fx-background-color: " + groupColor.getOrDefault(group, DETAIL_GROUP_COLOR) + ";");
            dot.setMinSize(8, 8);
            dot.setPrefSize(8, 8);
            dot.setMaxSize(8, 8);
            Label groupName = new Label(group);
            groupName.getStyleClass().add("metric-cap");
            Label count = new Label(I18n.t("%d 条", items.size()));
            count.getStyleClass().add("detail-label");
            Region sp = new Region();
            HBox.setHgrow(sp, Priority.ALWAYS);
            head.getChildren().addAll(dot, groupName, sp, count);
            body.getChildren().add(head);

            for (Entry e : items) {
                body.getChildren().add(buildRow(e, rows, sortable, swapAndRebuild));
            }
        }
    }

    /** 构建一个条目行：勾选框 + 色点 + 标签 + 当前值 + 形式下拉 +（可选）排序按钮。 */
    private static HBox buildRow(Entry e,
                                 List<Row> rows,
                                 boolean sortable,
                                 java.util.function.BiConsumer<Integer, Integer> swapAndRebuild) {
        Row row = null;
        for (Row r : rows) {
            if (r.key().equals(e.key())) {
                row = r;
                break;
            }
        }
        if (row == null) {
            CheckBox cb = new CheckBox();
            cb.setSelected(true);
            ComboBox<String> box = new ComboBox<>();
            box.getItems().addAll(barModeLabel(), textModeLabel());
            box.setValue(textModeLabel());
            row = new Row(e.key(), cb, box);
            rows.add(row);
        }

        Region dot = new Region();
        dot.getStyleClass().add("metric-dot");
        dot.setStyle("-fx-background-color: " + e.color() + ";");
        dot.setMinSize(7, 7);
        dot.setPrefSize(7, 7);
        dot.setMaxSize(7, 7);

        Label name = new Label(I18n.t(e.label()));
        name.getStyleClass().add("detail-label");
        name.setMaxWidth(150);
        Tooltip.install(name, new Tooltip(I18n.t(e.label())));
        Label value = new Label(I18n.t(TimeFormat.forDetail(e.label(), e.value())));
        value.getStyleClass().add("detail-value");
        value.setMaxWidth(200);
        value.setAlignment(Pos.CENTER_RIGHT);
        // 值可能被省略号截断：完整值放进悬浮提示
        Tooltip.install(value, new Tooltip(I18n.t(TimeFormat.forDetail(e.label(), e.value()))));

        Region sp = new Region();
        HBox.setHgrow(sp, Priority.ALWAYS);
        HBox line = new HBox(8);
        line.setAlignment(Pos.CENTER_LEFT);
        line.setPadding(new Insets(3, 4, 3, 4));
        line.getStyleClass().add("display-entry-row");
        line.getChildren().addAll(row.check(), dot, name, sp, value, row.modeBox());
        if (sortable) {
            Button up = new Button("↑");
            up.getStyleClass().add("button-ghost");
            up.setCursor(Cursor.HAND);
            up.setTooltip(new Tooltip(I18n.t("上移（提前展示）")));
            up.setOnAction(ev -> {
                int i = rowIndexOf(rows, e.key());
                swapAndRebuild.accept(i, i - 1);
            });
            Button down = new Button("↓");
            down.getStyleClass().add("button-ghost");
            down.setCursor(Cursor.HAND);
            down.setTooltip(new Tooltip(I18n.t("下移（延后展示）")));
            down.setOnAction(ev -> {
                int i = rowIndexOf(rows, e.key());
                swapAndRebuild.accept(i, i + 1);
            });
            line.getChildren().addAll(up, down);
        }
        return line;
    }

    private static int rowIndexOf(List<Row> rows, String key) {
        for (int i = 0; i < rows.size(); i++) {
            if (rows.get(i).key().equals(key)) {
                return i;
            }
        }
        return -1;
    }

    private static String formatMetricValue(BalanceSnapshot.MetricBlock m) {
        if (m.amount() == null) {
            return m.percent() == null ? "" : String.format("%.0f%%", m.percent());
        }
        String cur = m.currency();
        if ("tokens".equalsIgnoreCase(cur)) {
            return String.format("%,d", m.amount().longValue()) + " tok";
        }
        return String.format("%.2f %s", m.amount(), cur == null ? "" : cur);
    }
}
