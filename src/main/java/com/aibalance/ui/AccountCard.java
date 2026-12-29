package com.aibalance.ui;

import com.aibalance.i18n.I18n;

import com.aibalance.model.AccountConfig;
import com.aibalance.model.BalanceSnapshot;
import com.aibalance.model.ProviderId;
import com.aibalance.model.QuotaHierarchy;
import javafx.animation.Interpolator;
import javafx.animation.KeyFrame;
import javafx.animation.KeyValue;
import javafx.animation.Timeline;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.geometry.Side;
import javafx.scene.canvas.Canvas;
import javafx.scene.Cursor;
import javafx.scene.control.Button;
import javafx.scene.control.ContextMenu;
import javafx.scene.control.Label;
import javafx.scene.control.MenuItem;
import javafx.scene.control.SeparatorMenuItem;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.util.Duration;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.function.Consumer;

/**
 * 单个账户的余额卡片（双层嵌套结构：外层壳 + 内层芯）。
 */
public final class AccountCard extends VBox {

    /** 高端质感使用的缓动曲线（对应 cubic-bezier(0.16, 1, 0.3, 1)）。 */
    static final Interpolator SPRING = Interpolator.SPLINE(0.16, 1, 0.3, 1);

    private static final DateTimeFormatter TIME_FMT =
            DateTimeFormatter.ofPattern("HH:mm:ss").withZone(ZoneId.systemDefault());

    private final AccountConfig account;
    private final Consumer<AccountConfig> onEdit;
    private final Consumer<AccountConfig> onDelete;
    private final Consumer<AccountConfig> onRefresh;
    /** 停用/启用回调（由 MainView 注入：直接生效并持久化）。 */
    private final Consumer<AccountConfig> onToggle;
    private final boolean lightTheme;
    /** 展示条目保存后的持久化回调（由 MainView 注入，落盘 + 重绘）。 */
    private Runnable onEntriesSaved;

    private final VBox card = new VBox();
    private final Label providerName = new Label();
    private final Label billingTag = new Label();
    private final Label accountName = new Label();
    private final Label amountValue = new Label();
    private final Label amountCurrency = new Label();
    private final Label amountCaption = new Label();
    private final QuotaBarView quotaTrack;
    private final StackPane quotaStateSlot = new StackPane();
    private final VBox detailsBox = new VBox(6);
    private final VBox metricsBox = new VBox(6);
    private final HBox statusPill = new HBox(6);
    private final Region statusDot = new Region();
    private final Label statusText = new Label();
    private final Label updatedLabel = new Label();
    private final Region brandDot = new Region();

    private BalanceSnapshot current;

    public AccountCard(AccountConfig account,
                       Consumer<AccountConfig> onEdit,
                       Consumer<AccountConfig> onDelete,
                       Consumer<AccountConfig> onRefresh,
                       Consumer<AccountConfig> onToggle,
                       boolean lightTheme) {
        this.account = account;
        this.onEdit = onEdit;
        this.onDelete = onDelete;
        this.onRefresh = onRefresh;
        this.onToggle = onToggle;
        this.lightTheme = lightTheme;

        // 外层壳：与背景隔离的衬垫层，产生"嵌套机件"的层次感
        getStyleClass().add("card-shell");
        setPrefWidth(330);
        setMinWidth(300);
        setMaxWidth(340);

        // 内层芯：真实内容容器
        card.getStyleClass().add("card");
        VBox.setVgrow(card, Priority.ALWAYS);

        // 顶栏：品牌色圆点 + 服务名 + 菜单
        ProviderId pid = account.getProviderId();
        brandDot.getStyleClass().add("brand-dot");
        brandDot.setStyle("-fx-background-color: " + pid.getBrandColor() + ";");
        // min/max 必须一起锁：HBox 会把可缩放子节点拉伸到行高，只设 pref 会被拉成椭圆
        brandDot.setMinSize(8, 8);
        brandDot.setPrefSize(8, 8);
        brandDot.setMaxSize(8, 8);

        providerName.setText(pid.getDisplayName());
        providerName.getStyleClass().add("provider-name");

        billingTag.getStyleClass().add("billing-tag");
        billingTag.setTooltip(new javafx.scene.control.Tooltip(
                I18n.t("计费形态：%s（%s）", account.effectiveBillingMode().getLabel(),
                        account.effectiveBillingMode().getDescription())));
        billingTag.setText(account.effectiveBillingMode().getLabel());

        Button menu = new Button("⋯");
        menu.getStyleClass().add("card-menu");
        menu.setCursor(Cursor.HAND);
        menu.setTooltip(new javafx.scene.control.Tooltip(I18n.t("更多操作（立即刷新 / 编辑 / 删除等）")));
        menu.setOnAction(e -> showMenu(menu));

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        HBox top = new HBox(8, brandDot, providerName, billingTag, spacer, menu);
        top.setAlignment(Pos.CENTER_LEFT);

        // 账户名
        accountName.setText(account.getName());
        accountName.getStyleClass().add("account-name");

        // 金额行：主值使用中性高亮，不随品牌色跳色
        amountValue.getStyleClass().add("amount-value");
        amountCurrency.getStyleClass().add("amount-currency");
        amountCaption.getStyleClass().add("amount-caption");
        // 错误/说明信息可能较长：必须换行显示完整，否则超出的部分被省略号截断；
        // 换行宽度跟随卡片实际宽度（窗口变窄、卡片缩到 300px 时固定 280 会溢出内边距）
        amountCaption.maxWidthProperty().bind(card.widthProperty().subtract(34));
        amountCaption.setWrapText(true);
        quotaStateSlot.setAlignment(Pos.CENTER_LEFT);
        quotaStateSlot.setVisible(false);
        quotaStateSlot.setManaged(false);
        HBox amountRow = new HBox(8, amountValue, amountCurrency, quotaStateSlot);
        amountRow.setAlignment(Pos.BASELINE_LEFT);
        VBox amountBox = new VBox(1, amountRow, amountCaption);

        // 剩余额度进度条：由 QuotaBarView 用实心/灰斜纹/菱形表达有效额度。
        quotaTrack = new QuotaBarView(6, lightTheme, false);
        quotaTrack.getStyleClass().add("quota-track");
        quotaTrack.setVisible(false);
        quotaTrack.setManaged(false);

        // 能力区块（balance/usage/cost/quota/spendLimit 各维度独立指标，按能力自然适配）
        metricsBox.getStyleClass().add("card-metrics");
        metricsBox.setVisible(false);
        metricsBox.setManaged(false);

        // 明细（仅组首一条分隔线，不逐行描边）
        detailsBox.getStyleClass().add("card-details");

        // 页脚
        statusDot.setMinSize(6, 6);
        statusDot.setPrefSize(6, 6);
        statusDot.setMaxSize(6, 6);
        statusDot.getStyleClass().add("status-dot");
        statusText.getStyleClass().add("status-text");
        statusPill.getChildren().addAll(statusDot, statusText);
        statusPill.setAlignment(Pos.CENTER_LEFT);
        statusPill.setPadding(new Insets(2.5, 9, 2.5, 9));
        statusPill.getStyleClass().add("status-pill");

        updatedLabel.getStyleClass().add("card-time");
        Region footSpacer = new Region();
        HBox.setHgrow(footSpacer, Priority.ALWAYS);
        HBox footer = new HBox(8, statusPill, footSpacer, updatedLabel);
        footer.setAlignment(Pos.CENTER_LEFT);

        card.getChildren().addAll(top, accountName, amountBox, metricsBox, quotaTrack, detailsBox, footer);
        card.setSpacing(9);
        getChildren().add(card);

        setOnMouseClicked(e -> {
            if (e.getClickCount() == 2) {
                onEdit.accept(account);
            }
        });
    }

    public String accountId() {
        return account.getId();
    }

    /** 注入展示条目保存后的持久化回调（MainView 调用以落盘并重绘卡片）。 */
    public void setOnEntriesSaved(Runnable r) {
        this.onEntriesSaved = r;
    }

    public void update(BalanceSnapshot snap) {
        this.current = snap;

        statusPill.getStyleClass().removeAll("badge-ok", "badge-warn", "badge-err", "badge-muted");
        switch (snap.status()) {
            case OK -> {
                statusPill.getStyleClass().add("badge-ok");
                statusText.setText(I18n.t("在线"));
            }
            case UNAUTHORIZED -> {
                statusPill.getStyleClass().add("badge-warn");
                statusText.setText(I18n.t("Key 无效"));
            }
            case TIMEOUT -> {
                statusPill.getStyleClass().add("badge-err");
                statusText.setText(I18n.t("请求超时"));
            }
            case ERROR -> {
                statusPill.getStyleClass().add("badge-err");
                statusText.setText(I18n.t("查询失败"));
            }
            default -> {
                statusPill.getStyleClass().add("badge-muted");
                statusText.setText(I18n.t("未配置"));
            }
        }

        if (snap.primaryAmount() == null) {
            amountValue.setText(I18n.t("未获取"));
            amountCurrency.setText("");
        } else {
            String cur = snap.primaryCurrency();
            if ("tokens".equalsIgnoreCase(cur)) {
                amountValue.setText(String.format("%,d", snap.primaryAmount().longValue()));
                amountCurrency.setText("tokens");
            } else {
                amountValue.setText(String.format("%.2f", snap.primaryAmount()));
                amountCurrency.setText(cur == null ? "" : cur);
            }
        }
        amountCaption.setText(buildCaption(snap));
        java.util.Map<String, QuotaHierarchy.State> quotaStates = QuotaHierarchy.evaluate(snap);
        updateQuotaBar(snap, quotaStates.get("primary"));
        updateMetrics(snap);

        detailsBox.getChildren().clear();
        List<BalanceSnapshot.DetailLine> details = filterDetails(snap.details(), account.getDisplayEntries());
        if (details.size() > 5) {
            details = details.subList(0, 5);
        }
        if (details.isEmpty()) {
            // 用户明确配置过展示条目但一条明细都没选中：整块隐藏，不显示“暂无明细”占位
            boolean explicitlyConfigured = account.getDisplayEntries() != null;
            detailsBox.setVisible(!explicitlyConfigured);
            detailsBox.setManaged(!explicitlyConfigured);
            if (!explicitlyConfigured) {
                Label none = new Label(I18n.t("暂无明细"));
                none.getStyleClass().add("detail-label");
                detailsBox.getChildren().add(none);
            }
        } else {
            detailsBox.setVisible(true);
            detailsBox.setManaged(true);
            for (BalanceSnapshot.DetailLine line : details) {
                QuotaHierarchy.State quotaState = quotaStates.get(line.key());
                // 用户为明细选择「进度条」且值含可解析的「剩余 X%」时，渲染为小进度条；否则文字行
                if (EntryFormat.detailWantsBar(account.getEntryModes(), line.key(), line.value())) {
                    detailsBox.getChildren().add(buildDetailBarRow(line, quotaState));
                } else {
                    // 标签与值来自后端 provider 包：匹配逻辑用原文，显示时再翻译
                    Label label = new Label(I18n.t(line.label()));
                    label.getStyleClass().add("detail-label");
                    // 主界面时间统一为本地绝对时间（如 11-23 08:00），避免直接暴露 ISO/epoch
                    Label value = new Label(I18n.t(TimeFormat.forDetail(line.label(), line.value())));
                    value.getStyleClass().add("detail-value");
                    value.setMaxWidth(200);
                    value.setWrapText(true);
                    styleQuotaLabels(label, value, line.value(), quotaState);
                    Region spacer = new Region();
                    HBox.setHgrow(spacer, Priority.ALWAYS);
                    HBox row = new HBox(8);
                    boolean bottleneckWarning = quotaState != null
                            && QuotaBarView.showBottleneckMark(quotaState.effectivePercent(),
                                    quotaState.bottleneck());
                    Canvas mark = quotaState == null ? null
                            : QuotaStateMark.state(lightTheme, quotaState.blocked(),
                                    bottleneckWarning, 13);
                    if (mark != null) {
                        row.getChildren().add(mark);
                    }
                    row.getChildren().addAll(label, spacer, value);
                    row.setAlignment(Pos.CENTER_LEFT);
                    detailsBox.getChildren().add(row);
                }
            }
        }

        updatedLabel.setText(I18n.t("更新于 ") + TIME_FMT.format(snap.fetchedAt()));

        // 内容更新缓和过渡：明细与金额轻微淡入（不打断刷新节奏）
        javafx.animation.FadeTransition ft =
                new javafx.animation.FadeTransition(Duration.millis(200), detailsBox);
        ft.setFromValue(0.45);
        ft.setToValue(1.0);
        ft.setInterpolator(SPRING);
        ft.play();
    }

    /** 能力区块渲染：每个 MetricBlock 一行（能力色点 + 标签 + 数值），percent 时追加小进度条。
     *  按账户「展示条目」配置（具体数据条目 key 列表）过滤 + 排序；null 未配置时展示全部，
     *  空列表（明确全不选）或没有勾选任何能力区块时整块隐藏。 */
    private void updateMetrics(BalanceSnapshot snap) {
        List<BalanceSnapshot.MetricBlock> metrics = filterMetrics(snap.metrics(), account.getDisplayEntries());
        if (metrics == null || metrics.isEmpty()) {
            metricsBox.setVisible(false);
            metricsBox.setManaged(false);
            metricsBox.getChildren().clear();
            return;
        }
        metricsBox.getChildren().clear();
        for (BalanceSnapshot.MetricBlock m : metrics) {
            VBox block = new VBox(3);
            block.getStyleClass().add("metric-block");

            Region dot = new Region();
            dot.getStyleClass().add("metric-dot");
            dot.setStyle("-fx-background-color: " + m.capability().getColor() + ";");
            dot.setMinSize(7, 7);
            dot.setPrefSize(7, 7);
            dot.setMaxSize(7, 7);

            Label cap = new Label(m.capability().getLabel());
            cap.getStyleClass().add("metric-cap");
            Label lab = new Label(I18n.t(m.label()));
            lab.getStyleClass().add("detail-label");
            lab.setMaxWidth(150);
            lab.setWrapText(true);
            Region sp = new Region();
            HBox.setHgrow(sp, Priority.ALWAYS);
            Label val = new Label(formatMetric(m));
            val.getStyleClass().add("detail-value");
            val.setMaxWidth(150);
            val.setWrapText(true);
            HBox head = new HBox(6, dot, cap, lab, sp, val);
            head.setAlignment(Pos.CENTER_LEFT);
            block.getChildren().add(head);

            // 按「展示形式」配置决定是否渲染进度条：用户显式选文字则不渲染；
            // 未配置时带百分比的 metric 默认渲染进度条（兼容旧行为）
            String mode = EntryFormat.modeOf(account.getEntryModes(), m.key());
            if (m.percent() != null && !EntryFormat.MODE_TEXT.equals(mode)) {
                HBox track = new HBox();
                track.getStyleClass().add("quota-track");
                track.setMinHeight(5);
                track.setPrefHeight(5);
                track.setMaxHeight(5);
                Region fill = new Region();
                fill.getStyleClass().add("quota-fill");
                double ratio = Math.max(0, Math.min(100, m.percent())) / 100.0;
                fill.prefWidthProperty().bind(track.widthProperty().multiply(ratio));
                boolean exhausted = m.percent() <= 0.5;
                if (exhausted) {
                    track.getStyleClass().add("quota-track-empty");
                    fill.getStyleClass().add("quota-fill-empty");
                }
                track.getChildren().add(fill);
                javafx.scene.control.Tooltip.install(track,
                        new javafx.scene.control.Tooltip(I18n.t("%s 剩余 %.0f%%", I18n.t(m.label()), m.percent())));
                block.getChildren().add(track);
            }
            if (m.note() != null && !m.note().isBlank()) {
                Label note = new Label(I18n.t(m.note()));
                note.getStyleClass().add("detail-label");
                note.setWrapText(true);
                note.maxWidthProperty().bind(card.widthProperty().subtract(34));
                block.getChildren().add(note);
            }
            metricsBox.getChildren().add(block);
        }
        metricsBox.setVisible(true);
        metricsBox.setManaged(true);
    }

    /** 明细进度条行：标签 + 固定宽度小进度条 + 剩余百分比（完整值作为 tooltip）。 */
    private HBox buildDetailBarRow(BalanceSnapshot.DetailLine line, QuotaHierarchy.State quotaState) {
        Double pct = EntryFormat.parseRemainPercent(line.value());
        Label label = new Label(I18n.t(line.label()));
        label.getStyleClass().add("detail-label");
        label.setMaxWidth(150);
        label.setWrapText(true);

        QuotaBarView track = new QuotaBarView(5, lightTheme, false);
        track.getStyleClass().add("quota-track");
        track.setMinWidth(90);
        track.setPrefWidth(90);
        track.setMaxWidth(90);
        if (pct != null) {
            double raw = Math.max(0, Math.min(100, pct));
            double effective = quotaState != null ? quotaState.effectivePercent() : raw;
            boolean blocked = quotaState != null ? quotaState.blocked() : pct <= 0.0;
            boolean bottleneck = quotaState != null && quotaState.bottleneck();
            track.setState(raw, effective, blocked, bottleneck);
            javafx.scene.control.Tooltip.install(track,
                    new javafx.scene.control.Tooltip(I18n.t(line.label()) + " " + line.value()));
        }

        Label pctLabel = new Label(pct == null ? "" : String.format("%.0f%%", pct));
        pctLabel.getStyleClass().add("detail-value");
        pctLabel.setMinWidth(50);
        pctLabel.setAlignment(Pos.CENTER_RIGHT);
        styleQuotaLabels(label, pctLabel, line.value(), quotaState);

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        HBox row = new HBox(8);
        boolean bottleneckWarning = quotaState != null
                && QuotaBarView.showBottleneckMark(quotaState.effectivePercent(),
                        quotaState.bottleneck());
        Canvas mark = quotaState == null ? null
                : QuotaStateMark.state(lightTheme, quotaState.blocked(),
                        bottleneckWarning, 13);
        if (mark != null) {
            row.getChildren().add(mark);
        }
        row.getChildren().addAll(label, spacer, track, pctLabel);
        row.setAlignment(Pos.CENTER_LEFT);
        return row;
    }

    private void styleQuotaLabels(Label label, Label value, String rawValue,
                                  QuotaHierarchy.State state) {
        if (state == null) {
            return;
        }
        Double raw = EntryFormat.parseRemainPercent(rawValue);
        boolean zero = raw != null && raw <= 0.0;
        if (state.blocked() || zero) {
            if (zero) {
                value.setStyle("-fx-text-fill: " + QuotaBarView.redCss(lightTheme) + ";");
            } else {
                label.setOpacity(0.55);
                value.setOpacity(0.55);
            }
        } else if (QuotaBarView.showBottleneckMark(state.effectivePercent(), state.bottleneck())
                || state.constrained()) {
            String css = QuotaBarView.amberCss(lightTheme);
            label.setStyle("-fx-text-fill: " + css + ";");
            value.setStyle("-fx-text-fill: " + css + ";");
        }
    }

    private String formatMetric(BalanceSnapshot.MetricBlock m) {
        if (m.amount() == null) {
            return I18n.t("未获取");
        }
        String cur = m.currency();
        if ("tokens".equalsIgnoreCase(cur)) {
            return String.format("%,d tokens", m.amount().longValue());
        }
        return String.format("%.2f %s", m.amount(), cur == null ? "" : cur);
    }

    /**
     * 按「展示条目」配置（条目 key 列表）过滤 + 排序能力区块：
     * null 未配置返回全部；空列表（用户明确全不选）返回空；配置后仅返回勾选条目且保持用户顺序。
     * 配置里只有明细 key（没有任何能力区块 key）时表示用户未勾选任何能力区块 → 返回空；
     * 若确有本类别 key 但均与实际数据脱节（接口结构变化），回退显示全部。
     * 静态包内方法以便单元测试。
     */
    static List<BalanceSnapshot.MetricBlock> filterMetrics(
            List<BalanceSnapshot.MetricBlock> metrics, java.util.List<String> configuredKeys) {
        if (metrics == null || metrics.isEmpty()) {
            return metrics == null ? java.util.List.of() : metrics;
        }
        if (configuredKeys == null) {
            return metrics;
        }
        if (configuredKeys.isEmpty() || !hasCategorySelector(configuredKeys, false)) {
            return java.util.List.of();
        }
        java.util.Map<String, BalanceSnapshot.MetricBlock> byKey = new java.util.HashMap<>();
        for (BalanceSnapshot.MetricBlock m : metrics) {
            byKey.put(m.key(), m);
        }
        List<BalanceSnapshot.MetricBlock> ordered = new java.util.ArrayList<>();
        for (String k : configuredKeys) {
            if (k == null) {
                continue;
            }
            BalanceSnapshot.MetricBlock m = byKey.get(k.strip());
            if (m != null && !ordered.contains(m)) {
                ordered.add(m);
            }
        }
        return ordered.isEmpty() ? metrics : ordered;
    }

    /**
     * 按「展示条目」配置（条目 key 列表，含 "detail|标签"）过滤 + 排序明细行：
     * null 未配置返回全部；空列表（用户明确全不选）返回空；配置后仅返回勾选明细且保持用户顺序。
     * 配置里只有能力区块 key（没有 detail| 开头的 key）时表示用户未勾选任何明细 → 返回空；
     * 若确有明细 key 但均与实际数据脱节（接口结构变化），回退显示全部。
     * 静态包内方法以便单元测试。
     */
    static List<BalanceSnapshot.DetailLine> filterDetails(
            List<BalanceSnapshot.DetailLine> details, java.util.List<String> configuredKeys) {
        if (details == null || details.isEmpty()) {
            return details == null ? java.util.List.of() : details;
        }
        if (configuredKeys == null) {
            return details;
        }
        if (configuredKeys.isEmpty() || !hasCategorySelector(configuredKeys, true)) {
            return java.util.List.of();
        }
        java.util.Map<String, BalanceSnapshot.DetailLine> byKey = new java.util.HashMap<>();
        for (BalanceSnapshot.DetailLine d : details) {
            byKey.put(d.key(), d);
        }
        List<BalanceSnapshot.DetailLine> ordered = new java.util.ArrayList<>();
        for (String k : configuredKeys) {
            if (k == null) {
                continue;
            }
            BalanceSnapshot.DetailLine d = byKey.get(k.strip());
            if (d != null && !ordered.contains(d)) {
                ordered.add(d);
            }
        }
        return ordered.isEmpty() ? details : ordered;
    }

    /** 配置中是否存在指定类别的条目 key：明细以 "detail|" 开头，能力区块为其他非空 key。 */
    private static boolean hasCategorySelector(java.util.List<String> configuredKeys, boolean details) {
        for (String key : configuredKeys) {
            if (key == null || key.isBlank()) {
                continue;
            }
            boolean isDetailKey = key.strip().startsWith("detail|");
            if (isDetailKey == details) {
                return true;
            }
        }
        return false;
    }

    private String buildCaption(BalanceSnapshot snap) {
        // 快照文案来自后端 provider 包：统一在显示层翻译，后端保持中文原文
        String label = I18n.t(snap.primaryLabel());
        String msg = I18n.t(snap.message());
        if (label != null && !label.isBlank()) {
            return msg == null || msg.isBlank() ? label : I18n.t("%s，%s", label, msg);
        }
        return msg == null || msg.isBlank() ? "" : msg;
    }

    /** 剩余额度进度条：有结构化窗口时按换算后的有效比例绘制实心/灰斜纹。 */
    private void updateQuotaBar(BalanceSnapshot snap, QuotaHierarchy.State primaryState) {
        Double pct = snap.percent();
        if (pct == null) {
            quotaTrack.setVisible(false);
            quotaTrack.setManaged(false);
            setQuotaStateSlot(false, false);
            amountValue.setOpacity(1.0);
            amountCurrency.setOpacity(1.0);
            return;
        }
        double raw = Math.max(0, Math.min(100, pct));
        double effective = primaryState != null ? primaryState.effectivePercent() : raw;
        boolean blocked = primaryState != null && primaryState.blocked();
        boolean bottleneck = primaryState != null && primaryState.bottleneck();
        quotaTrack.setState(raw, effective, blocked, bottleneck);
        quotaTrack.setVisible(true);
        quotaTrack.setManaged(true);
        amountValue.setOpacity(blocked ? 0.45 : 1.0);
        amountCurrency.setOpacity(blocked ? 0.45 : 1.0);
        setQuotaStateSlot(blocked, QuotaBarView.showBottleneckMark(effective, bottleneck));
        // 主进度条悬停文本带上快照的主标签与说明（如"5 小时窗口剩余"），
        // 避免只写"额度/剩余"让用户误以为代表总额度
        String tipLabel = I18n.t(snap.primaryLabel());
        String tipMsg = I18n.t(snap.message());
        String tip = (tipLabel == null || tipLabel.isBlank())
                ? (tipMsg == null || tipMsg.isBlank() ? I18n.t("剩余额度") : tipMsg)
                : (tipMsg == null || tipMsg.isBlank() ? tipLabel : I18n.t("%s，%s", tipLabel, tipMsg));
        javafx.scene.control.Tooltip.install(quotaTrack,
                new javafx.scene.control.Tooltip(String.format("%s %.0f%%", tip, pct)));
    }

    private void setQuotaStateSlot(boolean blocked, boolean bottleneck) {
        quotaStateSlot.getChildren().clear();
        Canvas mark = QuotaStateMark.state(lightTheme, blocked, bottleneck, blocked ? 22 : 18);
        if (mark == null) {
            quotaStateSlot.setVisible(false);
            quotaStateSlot.setManaged(false);
        } else {
            quotaStateSlot.getChildren().add(mark);
            quotaStateSlot.setVisible(true);
            quotaStateSlot.setManaged(true);
        }
    }

    /** 卡片入场动画：淡入 + 上移（SPLINE 曲线）。 */
    public void playEntrance() {
        setOpacity(0);
        setTranslateY(12);
        Timeline tl = new Timeline(
                new KeyFrame(Duration.ZERO,
                        new KeyValue(opacityProperty(), 0, SPRING),
                        new KeyValue(translateYProperty(), 12, SPRING)),
                new KeyFrame(Duration.millis(440),
                        new KeyValue(opacityProperty(), 1, SPRING),
                        new KeyValue(translateYProperty(), 0, SPRING)));
        tl.play();
    }

    private void showMenu(Button anchor) {
        ContextMenu menu = new ContextMenu();
        MenuItem refresh = new MenuItem(I18n.t("立即刷新"));
        refresh.setOnAction(e -> onRefresh.accept(account));
        MenuItem entries = new MenuItem(I18n.t("展示条目…"));
        entries.setOnAction(e -> showEntriesDialog());
        MenuItem edit = new MenuItem(I18n.t("编辑账户"));
        edit.setOnAction(e -> onEdit.accept(account));
        MenuItem del = new MenuItem(I18n.t("删除账户"));
        del.setOnAction(e -> onDelete.accept(account));
        MenuItem toggle = new MenuItem(account.isEnabled() ? I18n.t("停用账户") : I18n.t("启用账户"));
        // 停用/启用是即时操作：直接交给 MainView 生效并落盘，
        // 不再借「编辑账户」对话框二次确认，避免「没点保存就不生效」的歧义
        toggle.setOnAction(e -> onToggle.accept(account));
        menu.getItems().addAll(refresh, entries, edit, toggle, new SeparatorMenuItem(), del);
        // 弹层显示前注入主题样式（ContextMenu 是独立弹层场景，默认走 Modena 皮肤）
        menu.setOnShowing(e -> applyMenuTheme(menu));
        // 用 Side.BOTTOM 标准锚定而非手工屏幕坐标：任何滚动/缩放/动画状态下都能弹在屏幕内
        menu.show(anchor, Side.BOTTOM, 0, 6);
    }

    /** 「展示条目」：勾选要在卡片展示的具体数据条目（基于最近一次快照，每厂商条目自然不同）+ 调整顺序
     *  + 选择每条目的展示形式（进度条/文字），保存后立即持久化并重绘卡片。 */
    private void showEntriesDialog() {
        javafx.scene.Node anchor = this;
        java.util.Optional<DisplayEntriesDialog.Result> result =
                DisplayEntriesDialog.show(anchor.getScene() == null ? null : anchor.getScene().getWindow(),
                        account, current, lightTheme);
        result.ifPresent(r -> {
            account.setDisplayEntries(r.keys());
            account.setEntryModes(r.modes());
            if (onEntriesSaved != null) {
                onEntriesSaved.run();
            } else {
                onRefresh.accept(account);
            }
        });
    }

    /** 为菜单弹层场景附加与主界面一致的主题样式表。 */
    private void applyMenuTheme(ContextMenu menu) {
        javafx.scene.Scene ms = menu.getScene();
        if (ms == null) {
            return;
        }
        String base = AccountCard.class.getResource("/com/aibalance/ui/app.css").toExternalForm();
        if (!ms.getStylesheets().contains(base)) {
            ms.getStylesheets().add(base);
        }
        if (lightTheme) {
            String light = AccountCard.class.getResource("/com/aibalance/ui/theme-light.css").toExternalForm();
            if (!ms.getStylesheets().contains(light)) {
                ms.getStylesheets().add(light);
            }
        }
    }

    public BalanceSnapshot current() {
        return current;
    }
}
