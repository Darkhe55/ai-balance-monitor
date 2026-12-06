package com.aibalance.ui;

import com.aibalance.i18n.I18n;
import com.aibalance.service.HttpSupport;
import javafx.collections.FXCollections;
import javafx.geometry.Insets;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.Priority;
import javafx.stage.Window;

import java.util.function.Consumer;

/**
 * 全局设置对话框：自动刷新开关、刷新间隔、网络模式（跟随系统/直连）、
 * 悬浮球自动收回开关、界面语言。保存后立即生效并持久化。
 *
 * <p>语言在点「保存」时切换：主界面在保存后立即重绘，不需要重启。
 * 下拉列表的取值一律按「选中项下标」解析，不依赖译文文本，
 * 因此切换语言后选项文案变化也不会影响已选中的值。
 */
final class PreferencesDialog {

    /** 设置项当前值（对话框输入输出）。 */
    static final class Preferences {
        boolean autoRefresh;
        int intervalSeconds;
        String proxyMode;
        boolean autoCollapseBall;
        /** 界面语言代码（见 {@link I18n#LANG_ZH} / {@link I18n#LANG_EN}）。 */
        String language;

        Preferences(boolean autoRefresh, int intervalSeconds, String proxyMode, boolean autoCollapseBall,
                    String language) {
            this.autoRefresh = autoRefresh;
            this.intervalSeconds = intervalSeconds;
            this.proxyMode = proxyMode;
            this.autoCollapseBall = autoCollapseBall;
            this.language = language;
        }
    }

    private PreferencesDialog() {
    }

    /** 刷新间隔下拉列表的秒数（与选项文案下标一一对应）。 */
    private static final int[] INTERVAL_SECONDS = {15, 30, 60, 300};

    /** 刷新间隔选项的中文原文（下标与 {@link #INTERVAL_SECONDS} 对应）。 */
    private static final String[] INTERVAL_KEYS = {"15 秒", "30 秒", "60 秒", "5 分钟"};

    /** 网络模式下拉列表：下标 0 = 跟随系统，1 = 直连。 */
    private static final String[] PROXY_KEYS = {"跟随系统", "直连"};

    /** 语言下拉列表：下标 0 = 简体中文，1 = English。 */
    private static final String[] LANGUAGE_CODES = {I18n.LANG_ZH, I18n.LANG_EN};

    private static final ButtonType saveTypeKey = new ButtonType("保存", ButtonBar.ButtonData.OK_DONE);
    private static final ButtonType cancelTypeKey = new ButtonType("取消", ButtonBar.ButtonData.CANCEL_CLOSE);

    /** 打开设置对话框；用户点「保存」时把新值交给 onApply 应用。 */
    static void show(Window owner, Preferences current, boolean light, Consumer<Preferences> onApply) {
        Dialog<Preferences> dialog = buildDialog(owner, current, light);
        dialog.setResultConverter(bt -> {
            if (bt == null || bt.getButtonData() != ButtonBar.ButtonData.OK_DONE) {
                return null;
            }
            return collect(dialog);
        });
        dialog.showAndWait().ifPresent(onApply);
    }

    /** 非阻塞打开设置对话框（供快照验证等不能在动画/布局脉冲中调用 showAndWait 的场景）。 */
    static void showNonBlocking(Window owner, Preferences current, boolean light, Consumer<Preferences> onApply) {
        Dialog<Preferences> dialog = buildDialog(owner, current, light);
        Button saveBtn = (Button) dialog.getDialogPane().lookupButton(saveTypeKey);
        saveBtn.setOnAction(e -> {
            onApply.accept(collect(dialog));
            dialog.hide();
        });
        dialog.show();
    }

    /** 按样式类取出对话框内容区里的唯一控件。 */
    private static Node lookup(Dialog<Preferences> dialog, String styleClass) {
        return dialog.getDialogPane().getContent().lookupAll(styleClass).stream().findFirst().orElse(null);
    }

    /** 把下拉列表的选中下标钳制到合法范围（未选中时回到第一项）。 */
    private static int indexOf(ComboBox<?> box) {
        int i = box.getSelectionModel().getSelectedIndex();
        return i < 0 || i >= box.getItems().size() ? 0 : i;
    }

    /** 从对话框控件收集设置值。 */
    private static Preferences collect(Dialog<Preferences> dialog) {
        CheckBox autoRefresh = (CheckBox) lookup(dialog, ".pref-auto-refresh");
        ComboBox<?> interval = (ComboBox<?>) lookup(dialog, ".combo-interval");
        ComboBox<?> proxy = (ComboBox<?>) lookup(dialog, ".combo-proxy");
        ComboBox<?> language = (ComboBox<?>) lookup(dialog, ".combo-language");
        CheckBox autoCollapse = (CheckBox) lookup(dialog, ".pref-auto-collapse");
        int seconds = INTERVAL_SECONDS[indexOf(interval)];
        String proxyMode = indexOf(proxy) == 1 ? HttpSupport.MODE_DIRECT : HttpSupport.MODE_SYSTEM;
        String lang = LANGUAGE_CODES[Math.min(indexOf(language), LANGUAGE_CODES.length - 1)];
        return new Preferences(autoRefresh.isSelected(), seconds, proxyMode,
                autoCollapse.isSelected(), lang);
    }

    /** 构建设置对话框（不含结果转换与展示）。 */
    private static Dialog<Preferences> buildDialog(Window owner, Preferences current, boolean light) {
        Dialog<Preferences> dialog = new Dialog<>();
        dialog.initOwner(owner);
        dialog.setTitle(I18n.t("设置"));
        dialog.getDialogPane().getStylesheets().add(
                PreferencesDialog.class.getResource("/com/aibalance/ui/app.css").toExternalForm());
        if (light) {
            dialog.getDialogPane().getStylesheets().add(
                    PreferencesDialog.class.getResource("/com/aibalance/ui/theme-light.css").toExternalForm());
        }
        dialog.getDialogPane().getStyleClass().add("settings-pane");
        dialog.getDialogPane().getButtonTypes().addAll(saveTypeKey, cancelTypeKey);

        CheckBox autoRefresh = new CheckBox(I18n.t("开启自动刷新（按间隔轮询各账户余额）"));
        autoRefresh.getStyleClass().add("pref-auto-refresh");
        autoRefresh.setSelected(current.autoRefresh);

        ComboBox<String> interval = new ComboBox<>();
        interval.getStyleClass().add("combo-interval");
        interval.setItems(FXCollections.observableArrayList(
                I18n.t(INTERVAL_KEYS[0]), I18n.t(INTERVAL_KEYS[1]),
                I18n.t(INTERVAL_KEYS[2]), I18n.t(INTERVAL_KEYS[3])));
        interval.getSelectionModel().select(intervalIndex(current.intervalSeconds));
        interval.setDisable(!current.autoRefresh);
        autoRefresh.selectedProperty().addListener((ob, o, n) -> interval.setDisable(!n));

        ComboBox<String> proxy = new ComboBox<>();
        proxy.getStyleClass().add("combo-proxy");
        proxy.setItems(FXCollections.observableArrayList(I18n.t(PROXY_KEYS[0]), I18n.t(PROXY_KEYS[1])));
        proxy.getSelectionModel().select(HttpSupport.MODE_DIRECT.equals(current.proxyMode) ? 1 : 0);
        proxy.setTooltip(new Tooltip(I18n.t(
                "网络模式：跟随系统代理 / 直连。出现 TLS 握手失败时可切换「直连」排查")));

        CheckBox autoCollapse = new CheckBox(I18n.t("悬浮球自动收回（鼠标离开缩略面板 3 秒后自动收起为悬浮球）"));
        autoCollapse.getStyleClass().add("pref-auto-collapse");
        autoCollapse.setSelected(current.autoCollapseBall);
        // 文案较长：允许换行并占满表单列，否则在对话框宽度内被省略号截断
        autoCollapse.setWrapText(true);
        autoCollapse.setMaxWidth(Double.MAX_VALUE);

        ComboBox<String> language = new ComboBox<>();
        language.getStyleClass().add("combo-language");
        language.setItems(FXCollections.observableArrayList(
                I18n.displayName(LANGUAGE_CODES[0]), I18n.displayName(LANGUAGE_CODES[1])));
        language.getSelectionModel().select(I18n.LANG_EN.equals(current.language) ? 1 : 0);
        language.setTooltip(new Tooltip(I18n.t("界面语言；保存后主界面立即重绘，无需重启")));

        GridPane grid = new GridPane();
        grid.setHgap(12);
        grid.setVgap(12);
        grid.setPadding(new Insets(18, 12, 8, 12));

        ColumnConstraints c0 = new ColumnConstraints();
        c0.setMinWidth(84);
        c0.setPrefWidth(104);
        c0.setMaxWidth(132);
        ColumnConstraints c1 = new ColumnConstraints();
        c1.setHgrow(Priority.ALWAYS);
        grid.getColumnConstraints().addAll(c0, c1);

        Label l1 = new Label(I18n.t("自动刷新"));
        l1.getStyleClass().add("form-label");
        grid.add(l1, 0, 0);
        grid.add(autoRefresh, 1, 0);

        Label l2 = new Label(I18n.t("刷新间隔"));
        l2.getStyleClass().add("form-label");
        interval.setMaxWidth(Double.MAX_VALUE);
        grid.add(l2, 0, 1);
        grid.add(interval, 1, 1);

        Label l3 = new Label(I18n.t("网络模式"));
        l3.getStyleClass().add("form-label");
        proxy.setMaxWidth(Double.MAX_VALUE);
        grid.add(l3, 0, 2);
        grid.add(proxy, 1, 2);

        Label l4 = new Label(I18n.t("悬浮球"));
        l4.getStyleClass().add("form-label");
        grid.add(l4, 0, 3);
        grid.add(autoCollapse, 1, 3);

        Label l5 = new Label(I18n.t("界面语言"));
        l5.getStyleClass().add("form-label");
        language.setMaxWidth(Double.MAX_VALUE);
        grid.add(l5, 0, 4);
        grid.add(language, 1, 4);

        Label hint = new Label(I18n.t("自动刷新关闭后仅手动刷新；间隔以秒计，改动立即生效。"));
        hint.getStyleClass().add("form-hint");
        hint.setWrapText(true);
        grid.add(hint, 0, 5, 2, 1);

        ScrollPane scroll = new ScrollPane(grid);
        scroll.setFitToWidth(true);
        scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        scroll.setVbarPolicy(ScrollPane.ScrollBarPolicy.AS_NEEDED);
        scroll.getStyleClass().add("dialog-scroll");
        dialog.getDialogPane().setContent(scroll);
        // 视口高度跟随内容：默认设置项完整显示，不出现滚动条
        DialogFit.fit(scroll, grid);
        dialog.setResizable(true);

        Button saveBtn = (Button) dialog.getDialogPane().lookupButton(saveTypeKey);
        saveBtn.setText(I18n.t("保存"));
        saveBtn.getStyleClass().add("button-primary");
        Button cancelBtn = (Button) dialog.getDialogPane().lookupButton(cancelTypeKey);
        cancelBtn.setText(I18n.t("取消"));
        cancelBtn.getStyleClass().add("button-ghost");

        return dialog;
    }

    /** 把已保存的间隔秒数换算成下拉列表下标（未知值按 60 秒处理）。 */
    private static int intervalIndex(int seconds) {
        for (int i = 0; i < INTERVAL_SECONDS.length; i++) {
            if (INTERVAL_SECONDS[i] == seconds) {
                return i;
            }
        }
        return 2;
    }
}
