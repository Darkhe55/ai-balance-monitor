package com.aibalance.ui;

import com.aibalance.model.AccountConfig;
import com.aibalance.model.BalanceSnapshot;
import com.aibalance.model.ProviderId;
import com.aibalance.model.QuotaHierarchy;
import com.aibalance.service.BalanceMonitor;
import com.aibalance.service.ConfigStore;
import com.aibalance.i18n.I18n;
import com.aibalance.service.HttpSupport;
import javafx.animation.FadeTransition;
import javafx.animation.Interpolator;
import javafx.animation.KeyFrame;
import javafx.animation.KeyValue;
import javafx.animation.Timeline;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.util.Duration;

import java.awt.Desktop;
import java.io.IOException;
import java.net.URI;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * 主仪表盘：头部工具栏 + 账户卡片流 + 底部状态栏。
 */
public final class MainView extends BorderPane {

    private static final DateTimeFormatter TIME_FMT =
            DateTimeFormatter.ofPattern("HH:mm:ss").withZone(ZoneId.systemDefault());

    /** 爱发电支持页链接（作者主页）。 */
    private static final String SUPPORT_URL = "https://afdian.com/a/darkh";

    private final ConfigStore configStore;
    private final BalanceMonitor monitor;
    private final HttpSupport http;

    private final FlowPane cardsPane = new FlowPane();
    private final Map<String, AccountCard> cards = new HashMap<>();
    private final Label statusLabel = new Label();
    private final Label footerRight = new Label();
    private final Button refreshButton = new Button(I18n.t("立即刷新"));
    private final SpinnerIcon spinner = new SpinnerIcon();
    private final Button settingsButton = new Button(I18n.t("设置"));
    private final Button addButton = new Button(I18n.t("+ 添加账户"));
    private final Button ballButton = new Button(I18n.t("悬浮球"));
    private final Button themeToggle = new Button();
    private final Button supportButton = new Button(I18n.t("爱发电支持"));
    private final VBox emptyState = new VBox();
    private final Label refreshTimeLabel = new Label();
    /** 已停用账户区块：停用后卡片会移出主网格，这里保留重新启用的入口。 */
    private final VBox disabledSection = new VBox(8);
    private final VBox disabledList = new VBox(6);
    /** 空状态文案（账户全部停用时与「还没有账户」区分开）。 */
    private final Label emptyTitle = new Label(I18n.t("还没有监控账户"));
    private final Label emptyHint = new Label(I18n.t("点击右上角「+ 添加账户」，接入你的 API Key 开始监控"));
    private final Label headerTitle = new Label(I18n.t("AI 余额监控"));
    private final Label headerSubtitle =
            new Label(I18n.t("实时掌握主流 AI 服务的 API 余额与用量配额"));
    private final Label disabledTitle = new Label(I18n.t("已停用账户"));

    private FloatingBallView ballView;

    private boolean lightTheme;

    /** 主题切换回调：App 用于同步主窗口/任务栏/托盘图标（悬浮球自身在 setLightTheme 内更新）。 */
    private java.util.function.Consumer<Boolean> themeListener = light -> {
    };

    private final StackPane refreshProgress = new StackPane();
    private final Region progressTrack = new Region();
    private final Region progressBar = new Region();
    private final Timeline progressAnim = new Timeline();
    private final FadeTransition cardsDim = new FadeTransition();

    private final Timeline countdown = new Timeline();
    private long nextRefreshEpoch = 0;

    public MainView(ConfigStore configStore, BalanceMonitor monitor, HttpSupport http, boolean lightTheme) {
        this.configStore = configStore;
        this.monitor = monitor;
        this.http = http;
        this.lightTheme = lightTheme;
        this.cachedAccounts = new ArrayList<>(configStore.load().getAccounts());
        this.themeToggle.setText(lightTheme ? I18n.t("深色") : I18n.t("浅色"));

        buildHeader();
        buildBody();
        buildFooter();
        applyPrefsToControls();
        updateEmptyState();
        updateDisabledSection();
        refreshStatusBar();
        startCountdown();
    }

    /** 当前是否为亮色主题（供对话框、卡片菜单同步主题）。 */
    public boolean isLightTheme() {
        return lightTheme;
    }

    /** 设置主题切换回调（App 用于同步窗口/托盘图标）。 */
    public void setThemeListener(java.util.function.Consumer<Boolean> listener) {
        this.themeListener = listener == null ? light -> {
        } : listener;
    }

    /** 快照验证用：向内存账户列表追加种子账户（不持久化）。 */
    void seedSnapshotAccounts(java.util.List<AccountConfig> seeds) {
        cachedAccounts.addAll(seeds);
        monitor.setAccounts(cachedAccounts);
    }

    /**
     * 快照验证钩子（--snapshot-quota）：把全部启用卡片覆盖为指定的剩余额度百分比快照，
     * 用于验证进度条填充与额度耗尽特殊样式。不写配置、不发请求。
     */
    void seedQuotaSnapshot(double pct) {
        for (AccountConfig acc : monitorAccounts()) {
            if (!acc.isEnabled()) {
                continue;
            }
            AccountCard card = cards.get(acc.getId());
            if (card == null) {
                continue;
            }
            BalanceSnapshot s = BalanceSnapshot.ok(acc.getProviderId(), acc.getId(), acc.getName())
                    .label("套餐额度").currency("%")
                    .amount(pct).percent(pct)
                    .message(String.format("剩余 %.0f%%", pct))
                    .build();
            card.update(s);
        }
    }

    /** 注入悬浮球视图（由 App 装配；悬浮球按钮与恢复回调由此联动）。 */
    public void setBallView(FloatingBallView ballView) {
        this.ballView = ballView;
    }

    /** 收集悬浮球缩略面板所需的账户行数据（名称/金额/剩余比例/状态）。 */
    public List<FloatingBallView.BallRow> collectBallRows() {
        Map<String, BalanceSnapshot> snaps = monitor.snapshotView();
        List<FloatingBallView.BallRow> out = new ArrayList<>();
        for (AccountConfig acc : monitorAccounts()) {
            // 停用账户已退出监控，悬浮球缩略面板同步隐藏，避免与主界面状态不一致
            if (!acc.isEnabled()) {
                continue;
            }
            ProviderId pid = acc.getProviderId();
            BalanceSnapshot s = snaps.get(acc.getId());
            BalanceSnapshot.Status status;
            String statusText;
            Double percent;
            if (s == null) {
                status = BalanceSnapshot.Status.NOT_CONFIGURED;
                statusText = I18n.t("未配置");
                percent = null;
            } else {
                status = s.status();
                percent = s.percent();
                statusText = switch (s.status()) {
                    case OK -> I18n.t("在线");
                    case UNAUTHORIZED -> I18n.t("Key 无效");
                    case TIMEOUT -> I18n.t("请求超时");
                    case ERROR -> I18n.t("查询失败");
                    default -> I18n.t("未配置");
                };
            }
            String amountText;
            if (s == null || s.primaryAmount() == null) {
                // 与主卡片一致：金额位固定显示「未获取」，状态位再区分未配置/失败，
                // 避免同一行出现两次「未配置」
                amountText = I18n.t("未获取");
            } else if ("tokens".equalsIgnoreCase(s.primaryCurrency())) {
                amountText = String.format("%,d", s.primaryAmount().longValue()) + " tokens";
            } else {
                String cur = s.primaryCurrency();
                amountText = String.format("%.2f", s.primaryAmount()) + (cur == null || cur.isBlank() ? "" : " " + cur);
            }
            String caption = s == null ? null : ballCaption(s);
            Double effectivePercent = null;
            boolean blocked = false;
            boolean bottleneck = false;
            if (s != null) {
                QuotaHierarchy.State primaryState = QuotaHierarchy.evaluate(s).get("primary");
                if (primaryState != null) {
                    effectivePercent = primaryState.effectivePercent();
                    blocked = primaryState.blocked();
                    bottleneck = primaryState.bottleneck();
                }
            }
            out.add(new FloatingBallView.BallRow(acc.getName(), pid.getDisplayName(),
                    pid.getBrandColor(), status, statusText, amountText, percent,
                    effectivePercent, blocked, bottleneck, caption,
                    s == null ? java.util.List.of()
                    : extractQuotaRows(s, acc.getDisplayEntries(), acc.getEntryModes())));
        }
        return out;
    }

    /**
     * 从明细行提取多额度窗口（不同时间段套餐）：每个"窗口/模型/月额度"明细行对应一个配额行，
     * 同名"…重置"行作为下一次刷新时间（重置行可能出现在窗口行之后）。
     * 遵守账户「展示条目」配置（displayEntries 过滤 + 排序）与展示形式（用户显式设为
     * 文字形式的窗口/模型行不再进入悬浮球，保证与主卡片勾选一致）。
     */
    /** 重置时间嵌在标签里的格式（如 GLM「5 小时窗口（重置 11-23 08:00）」）。 */
    private static final java.util.regex.Pattern EMBEDDED_RESET =
            java.util.regex.Pattern.compile("[（(]\\s*重置\\s*([^）)]+?)\\s*[）)]\\s*$");

    static java.util.List<FloatingBallView.QuotaRow> extractQuotaRows(BalanceSnapshot s,
                                                                      java.util.List<String> displayEntries,
                                                                      java.util.Map<String, String> entryModes) {
        java.util.List<FloatingBallView.QuotaRow> out = new java.util.ArrayList<>();
        if (s == null || s.details() == null) {
            return out;
        }
        // 先按「展示条目」配置过滤（与主卡片一致的可见明细）
        List<BalanceSnapshot.DetailLine> details = AccountCard.filterDetails(s.details(), displayEntries);
        java.util.Map<String, QuotaHierarchy.State> quotaStates = QuotaHierarchy.evaluate(s);
        // 第一遍：收集 <name>重置 → 时间（name = label 去掉"重置"）
        java.util.Map<String, String> resets = new java.util.HashMap<>();
        for (BalanceSnapshot.DetailLine d : details) {
            String lbl = d.label();
            String val = d.value();
            if (lbl == null || val == null || !lbl.endsWith("重置")) {
                continue;
            }
            resets.put(lbl.substring(0, lbl.length() - 2), formatResetTime(val));
        }
        // 第二遍：窗口/模型行（排除"…重置"行），按 name 匹配重置
        for (BalanceSnapshot.DetailLine d : details) {
            String lbl = d.label();
            String val = d.value();
            if (lbl == null || val == null || lbl.endsWith("重置")) {
                continue;
            }
            // 用户显式把该条目设为「文字」形式 → 悬浮球不生成进度条窗口行
            if (EntryFormat.MODE_TEXT.equals(EntryFormat.modeOf(entryModes, d.key()))) {
                continue;
            }
            // 部分厂商把重置时间嵌在标签里（GLM），拆出来放进独立的「下次刷新」列，
            // 避免悬浮球标签被截断后时间丢失。
            String displayLabel = lbl;
            String embeddedReset = null;
            java.util.regex.Matcher embedded = EMBEDDED_RESET.matcher(lbl);
            if (embedded.find()) {
                embeddedReset = embedded.group(1).strip();
                displayLabel = lbl.substring(0, embedded.start()).strip();
            }
            boolean windowQuota = displayLabel.contains("窗口");
            boolean monthlyQuota = displayLabel.equals("月总额度")
                    || displayLabel.equals("月 Code 额度");
            if (windowQuota || monthlyQuota) {
                String name = windowQuota
                        ? displayLabel.substring(0, displayLabel.length() - 2)
                        : displayLabel;
                String reset = resets.get(name);
                if (reset == null) {
                    reset = resets.get(name + "窗口");
                }
                if (reset == null && embeddedReset != null && !embeddedReset.isEmpty()) {
                    reset = formatResetTime(embeddedReset);
                }
                Double raw = EntryFormat.parseRemainPercent(val);
                QuotaHierarchy.State state = quotaStates.get("detail|" + lbl);
                if (state == null) {
                    state = quotaStates.get("detail|" + displayLabel);
                }
                if (state != null) {
                    out.add(new FloatingBallView.QuotaRow(displayLabel, raw,
                            state.effectivePercent(), state.blocked(), state.bottleneck(), reset));
                } else {
                    out.add(new FloatingBallView.QuotaRow(displayLabel, raw, reset));
                }
            } else if (displayLabel.startsWith("模型")) {
                out.add(new FloatingBallView.QuotaRow(displayLabel,
                        EntryFormat.parseRemainPercent(val), null));
            }
        }
        return out;
    }

    /**
     * 悬浮球重置时间展示：委托 {@link TimeFormat} 做自适应粒度
     * （≥1 天显示日期，&lt;1 天显示小时，再细到分钟/秒）。
     */
    static String formatResetTime(String raw) {
        return TimeFormat.relative(raw);
    }

    /** 可注入当前时刻的 {@link #formatResetTime(String)}，便于单元测试。 */
    static String formatResetTime(String raw, Instant now) {
        return TimeFormat.relative(raw, now);
    }

    private static String ballCaption(BalanceSnapshot s) {
        // 快照文案来自后端 provider 包：统一在显示层翻译，后端保持中文原文
        String label = I18n.t(s.primaryLabel());
        String msg = I18n.t(s.message());
        String base;
        if (label != null && !label.isBlank()) {
            base = msg == null || msg.isBlank() ? label : I18n.t("%s，%s", label, msg);
        } else {
            base = msg == null || msg.isBlank() ? "" : msg;
        }
        // 附加能力区块摘要（如 OpenAI Admin：费用 $12.34 · 用量 430,000 tokens）
        StringBuilder sb = new StringBuilder(base);
        for (BalanceSnapshot.MetricBlock m : s.metrics()) {
            if (sb.length() > 0) {
                sb.append(" · ");
            }
            sb.append(I18n.t(m.label())).append(" ");
            if (m.amount() == null) {
                sb.append(I18n.t("未获取"));
            } else if ("tokens".equalsIgnoreCase(m.currency())) {
                sb.append(String.format("%,d tokens", m.amount().longValue()));
            } else {
                sb.append(String.format("%.2f %s", m.amount(),
                        m.currency() == null ? "" : m.currency()));
            }
        }
        return sb.toString();
    }

    // ---------------------------------------------------------------- header

    private void buildHeader() {
        VBox titleBox = new VBox(2);
        headerTitle.getStyleClass().add("app-title");
        headerSubtitle.getStyleClass().add("app-subtitle");
        titleBox.getChildren().addAll(headerTitle, headerSubtitle);

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        spinner.setVisible(false);
        spinner.setManaged(false);
        StackPane spinnerWrap = new StackPane(spinner);
        spinnerWrap.setPadding(new Insets(0, 8, 0, 0));

        refreshButton.getStyleClass().add("button-primary");
        refreshButton.setOnAction(e -> refreshNow());

        addButton.getStyleClass().add("button-outline");
        addButton.setOnAction(e -> openAddDialog());

        ballButton.getStyleClass().add("button-outline");
        ballButton.setTooltip(new Tooltip(I18n.t(
                "最小化主窗口为桌面悬浮球；点击悬浮球展开缩略面板，随时查看余额与额度")));
        ballButton.setOnAction(e -> {
            if (ballView != null) {
                ballView.enterFloating();
            }
        });

        settingsButton.getStyleClass().add("button-ghost");
        settingsButton.setTooltip(new Tooltip(I18n.t(
                "全局设置：自动刷新开关、刷新间隔、网络模式（跟随系统/直连）、悬浮球自动收回")));
        settingsButton.setOnAction(e -> openPreferences());

        themeToggle.getStyleClass().add("theme-toggle");
        themeToggle.setTooltip(new Tooltip(I18n.t("切换明暗模式")));
        themeToggle.setOnAction(e -> toggleTheme());

        HBox controls = new HBox(8, spinnerWrap, settingsButton,
                themeToggle, refreshButton, addButton, ballButton);
        controls.setAlignment(Pos.CENTER_RIGHT);

        HBox header = new HBox(14, titleBox, spacer, controls);
        header.setPadding(new Insets(14, 28, 14, 28));
        header.getStyleClass().add("app-header");
        setTop(header);
    }

    // ---------------------------------------------------------------- body

    private void buildBody() {
        cardsPane.setHgap(16);
        cardsPane.setVgap(16);
        cardsPane.setPadding(new Insets(12, 28, 24, 28));

        // 已停用账户区块：账户停用后卡片会从主网格移除，这里给出重新启用入口
        buildDisabledSection();
        VBox content = new VBox(cardsPane, disabledSection);

        ScrollPane scroll = new ScrollPane(content);
        scroll.setFitToWidth(true);
        scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        scroll.getStyleClass().add("app-scroll");
        cardsPane.prefWrapLengthProperty().bind(
                scroll.widthProperty().subtract(56));

        emptyState.setAlignment(Pos.CENTER);
        emptyState.setSpacing(14);
        // 空状态是覆盖在内容区之上的浮层：必须让鼠标穿透，
        // 否则全部账户停用时会拦截「已停用账户」区块里「启用」按钮的点击
        emptyState.setMouseTransparent(true);
        emptyTitle.getStyleClass().add("empty-title");
        emptyHint.getStyleClass().add("empty-hint");
        emptyState.getChildren().addAll(buildEmptyIllustration(), emptyTitle, emptyHint);

        StackPane body = new StackPane(scroll, emptyState);

        // 刷新进度条：位于内容区顶部，仅刷新时可见
        progressTrack.getStyleClass().add("refresh-track");
        progressBar.getStyleClass().add("refresh-bar");
        refreshProgress.getChildren().addAll(progressTrack, progressBar);
        refreshProgress.setAlignment(Pos.TOP_LEFT);
        refreshProgress.getStyleClass().add("refresh-progress");
        refreshProgress.setVisible(false);
        refreshProgress.setManaged(false);
        progressBar.prefWidthProperty().bind(progressTrack.widthProperty().multiply(0.38));
        progressBar.prefHeightProperty().bind(progressTrack.heightProperty());
        progressBar.maxWidthProperty().bind(progressBar.prefWidthProperty());
        progressBar.maxHeightProperty().bind(progressBar.prefHeightProperty());
        javafx.scene.shape.Rectangle clip = new javafx.scene.shape.Rectangle();
        clip.widthProperty().bind(progressTrack.widthProperty());
        clip.heightProperty().bind(progressTrack.heightProperty());
        refreshProgress.setClip(clip);
        VBox.setVgrow(body, Priority.ALWAYS);

        VBox center = new VBox(refreshProgress, body);
        center.getStyleClass().add("app-body");
        setCenter(center);
    }

    private Node buildEmptyIllustration() {
        StackPane illus = new StackPane();
        illus.getStyleClass().add("empty-illus");
        illus.setMaxSize(96, 96);
        Region ringOuter = new Region();
        ringOuter.getStyleClass().add("empty-ring-outer");
        ringOuter.setPrefSize(84, 84);
        ringOuter.setMaxSize(84, 84);
        Region ringMid = new Region();
        ringMid.getStyleClass().add("empty-ring-mid");
        ringMid.setPrefSize(54, 54);
        ringMid.setMaxSize(54, 54);
        Region core = new Region();
        core.getStyleClass().add("empty-core");
        core.setPrefSize(20, 20);
        core.setMaxSize(20, 20);
        illus.getChildren().addAll(ringOuter, ringMid, core);

        // 波动动态：外层圆环缓慢呼吸（缩放），内层圆环随呼吸反向轻微移动，
        // 核心圆点做轻微脉冲（透明度），整体形成"待命呼吸"感。
        Timeline breath = new Timeline(
                new KeyFrame(Duration.ZERO,
                        new KeyValue(ringOuter.scaleXProperty(), 1.0, Interpolator.EASE_BOTH),
                        new KeyValue(ringOuter.scaleYProperty(), 1.0, Interpolator.EASE_BOTH),
                        new KeyValue(ringMid.scaleXProperty(), 1.0, Interpolator.EASE_BOTH),
                        new KeyValue(ringMid.scaleYProperty(), 1.0, Interpolator.EASE_BOTH),
                        new KeyValue(core.opacityProperty(), 0.62, Interpolator.EASE_BOTH)),
                new KeyFrame(Duration.millis(1600),
                        new KeyValue(ringOuter.scaleXProperty(), 1.08, Interpolator.EASE_BOTH),
                        new KeyValue(ringOuter.scaleYProperty(), 1.08, Interpolator.EASE_BOTH),
                        new KeyValue(ringMid.scaleXProperty(), 0.94, Interpolator.EASE_BOTH),
                        new KeyValue(ringMid.scaleYProperty(), 0.94, Interpolator.EASE_BOTH),
                        new KeyValue(core.opacityProperty(), 1.0, Interpolator.EASE_BOTH)),
                new KeyFrame(Duration.millis(3200),
                        new KeyValue(ringOuter.scaleXProperty(), 1.0, Interpolator.EASE_BOTH),
                        new KeyValue(ringOuter.scaleYProperty(), 1.0, Interpolator.EASE_BOTH),
                        new KeyValue(ringMid.scaleXProperty(), 1.0, Interpolator.EASE_BOTH),
                        new KeyValue(ringMid.scaleYProperty(), 1.0, Interpolator.EASE_BOTH),
                        new KeyValue(core.opacityProperty(), 0.62, Interpolator.EASE_BOTH)));
        breath.setCycleCount(Timeline.INDEFINITE);

        // 涟漪：外层圆环按 4 秒间隔做一次"扩展淡出"的透明描边脉冲，
        // 与呼吸叠加，形成缓慢的波纹感。
        Region ripple = new Region();
        ripple.getStyleClass().add("empty-ripple");
        ripple.setPrefSize(84, 84);
        ripple.setMaxSize(84, 84);
        ripple.setScaleX(0.82);
        ripple.setScaleY(0.82);
        ripple.setOpacity(0.0);
        illus.getChildren().add(0, ripple);
        Timeline rippleAnim = new Timeline(
                new KeyFrame(Duration.ZERO,
                        new KeyValue(ripple.opacityProperty(), 0.0, Interpolator.EASE_OUT),
                        new KeyValue(ripple.scaleXProperty(), 0.82, Interpolator.EASE_OUT),
                        new KeyValue(ripple.scaleYProperty(), 0.82, Interpolator.EASE_OUT)),
                new KeyFrame(Duration.millis(420),
                        new KeyValue(ripple.opacityProperty(), 0.5, Interpolator.EASE_OUT),
                        new KeyValue(ripple.scaleXProperty(), 1.0, Interpolator.EASE_OUT),
                        new KeyValue(ripple.scaleYProperty(), 1.0, Interpolator.EASE_OUT)),
                new KeyFrame(Duration.millis(1600),
                        new KeyValue(ripple.opacityProperty(), 0.0, Interpolator.EASE_IN),
                        new KeyValue(ripple.scaleXProperty(), 1.22, Interpolator.EASE_IN),
                        new KeyValue(ripple.scaleYProperty(), 1.22, Interpolator.EASE_IN)));
        rippleAnim.setCycleCount(Timeline.INDEFINITE);
        rippleAnim.play();
        breath.play();
        return illus;
    }

    // ---------------------------------------------------------------- footer

    private void buildFooter() {
        statusLabel.getStyleClass().add("footer-status");
        refreshTimeLabel.getStyleClass().add("footer-status");
        footerRight.getStyleClass().add("footer-status");
        HBox.setHgrow(refreshTimeLabel, Priority.ALWAYS);

        supportButton.getStyleClass().add("button-primary");
        supportButton.setTooltip(new Tooltip(I18n.t("喜欢这个工具？欢迎到爱发电支持作者，让项目持续更新")));
        supportButton.setOnAction(e -> openSupportUrl());

        HBox footer = new HBox(20, statusLabel, refreshTimeLabel, footerRight, supportButton);
        footer.setAlignment(Pos.CENTER_LEFT);
        footer.setPadding(new Insets(11, 28, 12, 28));
        footer.getStyleClass().add("app-footer");
        setBottom(footer);
    }

    /** 打开爱发电支持页面（系统默认浏览器）。 */
    private void openSupportUrl() {
        try {
            if (!Desktop.isDesktopSupported() || !Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
                throw new IOException("当前环境不支持自动打开浏览器");
            }
            Desktop.getDesktop().browse(URI.create(SUPPORT_URL));
        } catch (IOException ex) {
            Tooltip tip = new Tooltip(I18n.t("无法打开浏览器：请手动访问 ") + SUPPORT_URL);
            javafx.geometry.Point2D p = supportButton.localToScreen(0, 0);
            if (p != null) {
                tip.show(supportButton, p.getX(), p.getY() + supportButton.getHeight());
            } else {
                tip.show(supportButton, 0, 0);
            }
            java.util.Timer timer = new java.util.Timer();
            timer.schedule(new java.util.TimerTask() {
                @Override
                public void run() {
                    javafx.application.Platform.runLater(tip::hide);
                    timer.cancel();
                }
            }, 3200);
        }
    }

    // ---------------------------------------------------------- public API

    /** 立即刷新全部账户（UI 触发）。 */
    public void refreshNow() {
        if (monitor.isRefreshing()) {
            return;
        }
        spinner.setVisible(true);
        spinner.setManaged(true);
        refreshButton.setDisable(true);
        dimCards(0.85, 160);
        showProgress();
        monitor.refreshAll(() -> javafx.application.Platform.runLater(() -> {
            spinner.setVisible(false);
            spinner.setManaged(false);
            refreshButton.setDisable(false);
            dimCards(1.0, 260);
            hideProgress();
            updateCards();
            refreshStatusBar();
        }));
    }

    /** 刷新反馈：卡片轻微变暗，完成后恢复。 */
    private void dimCards(double to, long millis) {
        cardsDim.stop();
        cardsDim.setNode(cardsPane);
        cardsDim.setFromValue(cardsPane.getOpacity());
        cardsDim.setToValue(to);
        cardsDim.setDuration(javafx.util.Duration.millis(millis));
        cardsDim.play();
    }

    /** 顶部细进度条：刷新期间往复扫描。 */
    private void showProgress() {
        refreshProgress.setVisible(true);
        refreshProgress.setManaged(true);
        double w = progressTrack.getWidth();
        if (w <= 0) {
            w = 320;
        }
        progressBar.setTranslateX(-w * 0.38);
        progressAnim.stop();
        progressAnim.getKeyFrames().setAll(
                new KeyFrame(Duration.ZERO,
                        new KeyValue(progressBar.translateXProperty(), -w * 0.38, Interpolator.LINEAR)),
                new KeyFrame(Duration.millis(1300),
                        new KeyValue(progressBar.translateXProperty(), w, Interpolator.LINEAR)));
        progressAnim.setCycleCount(Timeline.INDEFINITE);
        progressAnim.play();
    }

    private void hideProgress() {
        progressAnim.stop();
        refreshProgress.setVisible(false);
        refreshProgress.setManaged(false);
    }

    public void updateCards() {
        Map<String, BalanceSnapshot> snaps = monitor.snapshotView();
        List<AccountConfig> accs = monitorAccounts();

        List<String> toRemove = new ArrayList<>(cards.keySet());
        for (AccountConfig acc : accs) {
            if (!acc.isEnabled()) {
                continue;
            }
            toRemove.remove(acc.getId());
            AccountCard card = cards.get(acc.getId());
            BalanceSnapshot snap = snaps.get(acc.getId());
            if (card == null) {
                card = new AccountCard(acc, this::openEditDialog, this::deleteAccount,
                        this::refreshOne, this::toggleAccount, lightTheme);
                card.setOnEntriesSaved(this::persist);
                cards.put(acc.getId(), card);
                cardsPane.getChildren().add(card);
                if (snap != null) {
                    card.update(snap);
                }
                card.playEntrance();
            } else if (snap != null) {
                card.update(snap);
            }
        }
        for (String id : toRemove) {
            AccountCard gone = cards.remove(id);
            if (gone != null) {
                cardsPane.getChildren().remove(gone);
            }
        }
        updateEmptyState();
        updateDisabledSection();
    }

    /** 构建「已停用账户」区块（仅在存在停用账户时可见）。 */
    private void buildDisabledSection() {
        disabledTitle.getStyleClass().add("disabled-section-title");
        disabledList.getStyleClass().add("disabled-list");
        disabledSection.getStyleClass().add("disabled-section");
        disabledSection.getChildren().addAll(disabledTitle, disabledList);
        disabledSection.setVisible(false);
        disabledSection.setManaged(false);
    }

    /**
     * 刷新「已停用账户」列表。
     *
     * <p>停用账户的卡片会从主界面移除（其「⋯」菜单里的「启用账户」也随之不可达），
     * 这里列出全部停用账户并提供一键重新启用。
     */
    private void updateDisabledSection() {
        List<AccountConfig> disabled = new ArrayList<>();
        for (AccountConfig acc : monitorAccounts()) {
            if (!acc.isEnabled()) {
                disabled.add(acc);
            }
        }
        disabledList.getChildren().clear();
        if (disabled.isEmpty()) {
            disabledSection.setVisible(false);
            disabledSection.setManaged(false);
            return;
        }
        for (AccountConfig acc : disabled) {
            disabledList.getChildren().add(buildDisabledRow(acc));
        }
        disabledSection.setVisible(true);
        disabledSection.setManaged(true);
    }

    /** 单个停用账户的条目：品牌点 + 名称 + 服务名 + 「启用」按钮。 */
    private Node buildDisabledRow(AccountConfig acc) {
        Region dot = new Region();
        dot.getStyleClass().add("brand-dot");
        dot.setStyle("-fx-background-color: " + acc.getProviderId().getBrandColor() + ";");
        // min/max 必须一起锁：HBox 会把可缩放子节点拉伸到行高，只设 pref 会被拉成椭圆
        dot.setMinSize(8, 8);
        dot.setPrefSize(8, 8);
        dot.setMaxSize(8, 8);

        Label name = new Label(acc.getName());
        name.getStyleClass().add("disabled-name");
        Label provider = new Label(acc.getProviderId().getDisplayName());
        provider.getStyleClass().add("disabled-provider");

        Button enable = new Button(I18n.t("启用"));
        enable.getStyleClass().add("button-outline");
        enable.setTooltip(new Tooltip(I18n.t("重新启用该账户，恢复余额与配额监控")));
        enable.setOnAction(e -> enableAccount(acc));

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        HBox row = new HBox(8, dot, name, provider, spacer, enable);
        row.setAlignment(Pos.CENTER_LEFT);
        row.getStyleClass().add("disabled-row");
        return row;
    }

    /** 重新启用停用账户：立即生效并持久化，卡片随之回到主界面。 */
    private void enableAccount(AccountConfig acc) {
        acc.setEnabled(true);
        persist();
    }

    /** 停用/启用账户：卡片菜单点击后立即生效并持久化，卡片随之移出/回到主界面。 */
    private void toggleAccount(AccountConfig cfg) {
        cfg.setEnabled(!cfg.isEnabled());
        persist();
    }

    /** 只更新指定账户的卡片（单个快照异步返回时调用，先获取先显示）。 */
    public void updateCardForAccount(String accountId) {
        AccountCard card = cards.get(accountId);
        if (card == null) {
            // 卡片还没创建，走完整刷新
            updateCards();
            return;
        }
        BalanceSnapshot snap = monitor.snapshotView().get(accountId);
        if (snap != null) {
            card.update(snap);
        }
    }

    private void updateEmptyState() {
        boolean hasActive = monitorAccounts().stream().anyMatch(AccountConfig::isEnabled);
        boolean hasDisabled = monitorAccounts().stream().anyMatch(a -> !a.isEnabled());
        boolean show = !hasActive;
        // 账户全部停用时不能说「还没有监控账户」：账号还在，只是被停用了，
        // 空状态要指向「已停用账户」里的重新启用入口。
        if (hasDisabled) {
            emptyTitle.setText(I18n.t("所有账户都已停用"));
            emptyHint.setText(I18n.t(
                    "在上方「已停用账户」中点击「启用」恢复监控；也可以点击右上角「+ 添加账户」接入新的 API Key"));
        } else {
            emptyTitle.setText(I18n.t("还没有监控账户"));
            emptyHint.setText(I18n.t("点击右上角「+ 添加账户」，接入你的 API Key 开始监控"));
        }
        if (emptyState.isVisible() == show) {
            return;
        }
        // 空状态出现/消失使用缓和过渡（淡入淡出 + 轻微上移/下移）
        if (show) {
            emptyState.setVisible(true);
            emptyState.setManaged(true);
            emptyState.setOpacity(0);
            emptyState.setTranslateY(8);
            FadeTransition ft = new FadeTransition(Duration.millis(360), emptyState);
            ft.setFromValue(0);
            ft.setToValue(1);
            ft.setInterpolator(Interpolator.EASE_BOTH);
            ft.play();
            javafx.animation.TranslateTransition tt =
                    new javafx.animation.TranslateTransition(Duration.millis(360), emptyState);
            tt.setFromY(8);
            tt.setToY(0);
            tt.setInterpolator(Interpolator.EASE_BOTH);
            tt.play();
        } else {
            FadeTransition ft = new FadeTransition(Duration.millis(200), emptyState);
            ft.setFromValue(emptyState.getOpacity());
            ft.setToValue(0);
            ft.setInterpolator(Interpolator.EASE_BOTH);
            ft.setOnFinished(e -> {
                emptyState.setVisible(false);
                emptyState.setManaged(false);
            });
            ft.play();
        }
    }

    public void refreshStatusBar() {
        Map<String, BalanceSnapshot> snaps = monitor.snapshotView();
        // 统计口径必须与「共 N 个账户」一致：只统计启用中的账户。
        // 停用账户后端仍会探测，若一并计入会出现「共 1 个账户，正常 3」的矛盾数字。
        List<String> enabledIds = monitorAccounts().stream()
                .filter(AccountConfig::isEnabled)
                .map(AccountConfig::getId)
                .toList();
        long ok = enabledIds.stream()
                .map(snaps::get)
                .filter(Objects::nonNull)
                .filter(s -> s.status() == BalanceSnapshot.Status.OK)
                .count();
        long bad = enabledIds.stream()
                .map(snaps::get)
                .filter(Objects::nonNull)
                .filter(s -> s.status() == BalanceSnapshot.Status.UNAUTHORIZED
                        || s.status() == BalanceSnapshot.Status.ERROR
                        || s.status() == BalanceSnapshot.Status.TIMEOUT)
                .count();
        // 其余（未取到快照 / 未配置）都算未配置，保证三项之和等于账户总数
        long unset = enabledIds.size() - ok - bad;
        long total = enabledIds.size();
        statusLabel.setText(I18n.t("共 %d 个账户，正常 %d，异常 %d，未配置 %d",
                total, ok, bad, unset));

        long last = monitor.lastRefreshAt();
        footerRight.setText(last == 0 ? I18n.t("尚未刷新")
                : I18n.t("最近刷新 ") + TIME_FMT.format(Instant.ofEpochMilli(last)));
    }

    private void startCountdown() {
        countdown.getKeyFrames().setAll(new KeyFrame(Duration.seconds(1), e -> {
            long iv = monitor.refreshIntervalSeconds();
            long now = System.currentTimeMillis();
            if (monitor.lastRefreshAt() == 0) {
                refreshTimeLabel.setText(I18n.t("等待首次刷新…"));
            } else if (iv <= 0) {
                refreshTimeLabel.setText(I18n.t("自动刷新已关闭（手动模式）"));
            } else {
                long next = nextRefreshEpoch;
                long remain = Math.max(0, (next - now) / 1000);
                refreshTimeLabel.setText(I18n.t("下次刷新 %d 秒后", remain));
            }
        }));
        countdown.setCycleCount(Timeline.INDEFINITE);
        countdown.play();
    }

    // ---------------------------------------------------------- account ops

    private List<AccountConfig> monitorAccounts() {
        return new ArrayList<>(monitorAccountsRef());
    }

    private List<AccountConfig> monitorAccountsRef() {
        // BalanceMonitor 内部持有最新列表，这里通过快照视图间接获取。
        // 为保证单一事实来源，MainView 在每次变更后主动调用 syncFromConfig()。
        return cachedAccounts;
    }

    private List<AccountConfig> cachedAccounts = List.of();

    private void syncFromConfig() {
        cachedAccounts = new ArrayList<>(configStore.load().getAccounts());
        monitor.setAccounts(cachedAccounts);
        updateCards();
        refreshStatusBar();
    }

    private void openAddDialog() {
        javafx.stage.Window win = getScene() == null ? null : getScene().getWindow();
        SettingsDialog.showNew(win, cachedAccounts, lightTheme)
                .ifPresent(newCfg -> {
                    cachedAccounts.add(newCfg);
                    persist();
                });
    }

    /** 无阻塞打开添加对话框（供无头验证钩子使用）。 */
    void openAddDialogNonBlocking() {
        openAddDialogNonBlocking(null);
    }

    /** 无阻塞打开添加对话框，可指定默认服务（供无头验证钩子使用）。 */
    void openAddDialogNonBlocking(ProviderId defaultProvider) {
        javafx.stage.Window win = getScene() == null ? null : getScene().getWindow();
        if (defaultProvider == null) {
            SettingsDialog.showNewNonBlocking(win, cachedAccounts, lightTheme);
        } else {
            SettingsDialog.showNewNonBlocking(win, cachedAccounts, lightTheme, defaultProvider);
        }
    }

    private void openEditDialog(AccountConfig cfg) {
        javafx.stage.Window win = getScene() == null ? null : getScene().getWindow();
        SettingsDialog.showEdit(win, cfg, cachedAccounts, lightTheme)
                .ifPresent(updated -> {
                    for (int i = 0; i < cachedAccounts.size(); i++) {
                        if (cachedAccounts.get(i).getId().equals(updated.getId())) {
                            cachedAccounts.set(i, updated);
                            break;
                        }
                    }
                    persist();
                });
    }

    private void deleteAccount(AccountConfig cfg) {
        // 删除不可撤销：必须由用户在确认框里明确点「删除」才执行
        if (!confirmDelete(cfg)) {
            return;
        }
        cachedAccounts.removeIf(a -> a.getId().equals(cfg.getId()));
        persist();
    }

    /** 删除账户的二次确认对话框（统一主题 + 层次化版式，返回是否确认删除）。 */
    private boolean confirmDelete(AccountConfig cfg) {
        javafx.stage.Window win = getScene() == null ? null : getScene().getWindow();
        Alert alert = new Alert(Alert.AlertType.CONFIRMATION);
        if (win != null) {
            alert.initOwner(win);
        }
        alert.setTitle(I18n.t("删除账户"));
        // 不用 Alert 默认的「头部条带 + 正文区」两段式布局：两段高度接近，
        // 视觉上被平均切分，删的是哪个账户、后果是什么都不突出。
        // 改为单一内容区自绘层次：标题 → 目标账户（高亮卡片）→ 后果说明。
        alert.setHeaderText(null);
        alert.setContentText(null);
        alert.getDialogPane().setContent(buildDeleteConfirmContent(cfg));
        ButtonType okType = new ButtonType(I18n.t("删除"), ButtonBar.ButtonData.OK_DONE);
        ButtonType cancelType = new ButtonType(I18n.t("取消"), ButtonBar.ButtonData.CANCEL_CLOSE);
        alert.getDialogPane().getButtonTypes().setAll(okType, cancelType);
        DialogTheme.apply(alert.getDialogPane(), lightTheme, "confirm-pane");
        // 危险操作用警示色按钮，取消用弱化样式：一眼能看出哪个按钮会真的删
        Button okBtn = (Button) alert.getDialogPane().lookupButton(okType);
        if (okBtn != null) {
            okBtn.getStyleClass().add("button-danger");
        }
        Button cancelBtn = (Button) alert.getDialogPane().lookupButton(cancelType);
        if (cancelBtn != null) {
            cancelBtn.getStyleClass().add("button-ghost");
        }
        return alert.showAndWait().orElse(cancelType) == okType;
    }

    /**
     * 删除确认的内容区：警示图标 + 标题 → 目标账户高亮卡片 → 后果说明。
     *
     * <p>把「删的是谁」放在视觉重心（带品牌色圆点的卡片），后果说明退为次级文字，
     * 避免旧版三段等高、找不到重点的问题。
     */
    private Node buildDeleteConfirmContent(AccountConfig cfg) {
        Label bang = new Label("!");
        bang.getStyleClass().add("confirm-icon-text");
        StackPane icon = new StackPane(bang);
        icon.getStyleClass().add("confirm-icon");
        icon.setMinSize(30, 30);
        icon.setPrefSize(30, 30);
        icon.setMaxSize(30, 30);

        Label title = new Label(I18n.t("删除账户"));
        title.getStyleClass().add("confirm-title");
        Label sub = new Label(I18n.t("此操作无法撤销"));
        sub.getStyleClass().add("confirm-sub");
        VBox headText = new VBox(2, title, sub);
        HBox head = new HBox(12, icon, headText);
        head.setAlignment(Pos.CENTER_LEFT);

        Region dot = new Region();
        dot.getStyleClass().add("brand-dot");
        dot.setStyle("-fx-background-color: " + cfg.getProviderId().getBrandColor() + ";");
        dot.setMinSize(8, 8);
        dot.setPrefSize(8, 8);
        dot.setMaxSize(8, 8);
        Label name = new Label(cfg.getName());
        name.getStyleClass().add("confirm-target-name");
        Label provider = new Label(cfg.getProviderId().getDisplayName());
        provider.getStyleClass().add("confirm-target-provider");
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        HBox target = new HBox(8, dot, name, provider, spacer);
        target.setAlignment(Pos.CENTER_LEFT);
        target.getStyleClass().add("confirm-target");

        Label note = new Label(I18n.t("该账户的 API Key 将从本机移除，余额与配额监控同时停止。"));
        note.getStyleClass().add("confirm-note");
        note.setWrapText(true);
        note.setMaxWidth(360);

        VBox body = new VBox(14, head, target, note);
        body.getStyleClass().add("confirm-body");
        return body;
    }

    private void refreshOne(AccountConfig cfg) {
        monitor.refreshOne(cfg, () -> javafx.application.Platform.runLater(this::updateCards));
    }

    private void persist() {
        // 保留磁盘上的主题等字段，账户变更不得改写用户主题选择
        ConfigStore.AppConfig cfg = configStore.load();
        cfg.setRefreshIntervalSeconds((int) monitor.refreshIntervalSeconds());
        cfg.setProxyMode(http.proxyMode());
        cfg.setAccounts(cachedAccounts);
        configStore.save(cfg);
        monitor.setAccounts(cachedAccounts);
        updateCards();
        refreshStatusBar();
    }

    /** 切换明暗主题：更新样式表与持久化配置（悬浮球同步跟随）。 */
    private void toggleTheme() {
        lightTheme = !lightTheme;
        themeToggle.setText(lightTheme ? I18n.t("深色") : I18n.t("浅色"));
        Scene scene = getScene();
        if (scene != null) {
            String lightCss = Objects.requireNonNull(
                    getClass().getResource("/com/aibalance/ui/theme-light.css")).toExternalForm();
            if (lightTheme) {
                if (!scene.getStylesheets().contains(lightCss)) {
                    scene.getStylesheets().add(lightCss);
                }
            } else {
                scene.getStylesheets().remove(lightCss);
            }
        }
        if (ballView != null) {
            ballView.setLightTheme(lightTheme);
        }
        // 系统标题栏由 DWM 绘制、不随 stylesheet 变化，必须单独通知系统，
        // 否则深色界面会配一条白色标题栏。
        if (scene != null && scene.getWindow() instanceof javafx.stage.Stage st) {
            WinTitleBar.applyDarkMode(st.getTitle(), !lightTheme);
        }
        ConfigStore.AppConfig cfg = configStore.load();
        cfg.setTheme(lightTheme ? "light" : "dark");
        configStore.save(cfg);
        // 主窗口/任务栏/托盘图标随主题切换（持久化由上面的 configStore.save 完成）
        themeListener.accept(lightTheme);

        // 主题切换缓和过渡：内容区轻微淡入，避免生硬跳变
        Node body = getCenter();
        if (body != null) {
            FadeTransition ft = new FadeTransition(Duration.millis(220), body);
            ft.setFromValue(0.35);
            ft.setToValue(1.0);
            ft.setInterpolator(Interpolator.EASE_BOTH);
            body.setOpacity(0.35);
            ft.play();
        }
    }

    /**
     * 语言切换后重绘全部界面文案（由 {@link I18n} 的监听回调触发，须在 FX 线程调用）。
     *
     * <p>账户卡片在构造时取译文，因此这里清空卡片缓存并整体重建；
     * 其余固定控件直接重设文本与悬浮提示。
     */
    public void relabel() {
        headerTitle.setText(I18n.t("AI 余额监控"));
        headerSubtitle.setText(I18n.t("实时掌握主流 AI 服务的 API 余额与用量配额"));
        refreshButton.setText(I18n.t("立即刷新"));
        settingsButton.setText(I18n.t("设置"));
        addButton.setText(I18n.t("+ 添加账户"));
        ballButton.setText(I18n.t("悬浮球"));
        supportButton.setText(I18n.t("爱发电支持"));
        themeToggle.setText(lightTheme ? I18n.t("深色") : I18n.t("浅色"));
        ballButton.setTooltip(new Tooltip(I18n.t(
                "最小化主窗口为桌面悬浮球；点击悬浮球展开缩略面板，随时查看余额与额度")));
        settingsButton.setTooltip(new Tooltip(I18n.t(
                "全局设置：自动刷新开关、刷新间隔、网络模式（跟随系统/直连）、悬浮球自动收回")));
        themeToggle.setTooltip(new Tooltip(I18n.t("切换明暗模式")));
        supportButton.setTooltip(new Tooltip(I18n.t("喜欢这个工具？欢迎到爱发电支持作者，让项目持续更新")));
        disabledTitle.setText(I18n.t("已停用账户"));
        // 卡片文案在构造时取译文：整体重建才能换语言
        cards.clear();
        cardsPane.getChildren().clear();
        updateCards();
        refreshStatusBar();
    }

    // ---------------------------------------------------------- interval

    private void applyPrefsToControls() {
        applyInterval(monitor.refreshIntervalSeconds());
    }

    /** 打开全局设置对话框：自动刷新、间隔、网络模式、悬浮球自动收回。 */
    void openPreferences() {
        javafx.stage.Window win = getScene() == null ? null : getScene().getWindow();
        ConfigStore.AppConfig cfg = configStore.load();
        PreferencesDialog.Preferences current = new PreferencesDialog.Preferences(
                monitor.refreshIntervalSeconds() > 0,
                (int) monitor.refreshIntervalSeconds(),
                http.proxyMode(),
                cfg.isAutoCollapseBall(),
                I18n.language());
        PreferencesDialog.show(win, current, lightTheme, this::applyPreferences);
    }

    /** 非阻塞打开设置对话框（供快照验证钩子使用）。 */
    void openPreferencesNonBlocking() {
        javafx.stage.Window win = getScene() == null ? null : getScene().getWindow();
        ConfigStore.AppConfig cfg = configStore.load();
        PreferencesDialog.Preferences current = new PreferencesDialog.Preferences(
                monitor.refreshIntervalSeconds() > 0,
                (int) monitor.refreshIntervalSeconds(),
                http.proxyMode(),
                cfg.isAutoCollapseBall(),
                I18n.language());
        PreferencesDialog.showNonBlocking(win, current, lightTheme, this::applyPreferences);
    }

    /** 应用设置对话框结果：立即生效并持久化。 */
    private void applyPreferences(PreferencesDialog.Preferences p) {
        long seconds = p.autoRefresh ? p.intervalSeconds : 0;
        applyInterval(seconds);
        http.setProxyMode(p.proxyMode);
        if (ballView != null) {
            ballView.setAutoCollapseEnabled(p.autoCollapseBall);
        }
        ConfigStore.AppConfig saved = configStore.load();
        saved.setRefreshIntervalSeconds((int) seconds);
        saved.setProxyMode(p.proxyMode);
        saved.setAutoCollapseBall(p.autoCollapseBall);
        configStore.save(saved);
        if (p.language != null && !p.language.equals(I18n.language())) {
            // 先落盘再切换：I18n 监听者会立即重绘主界面、悬浮球、窗口标题与托盘
            UiStateStore.saveLanguage(configStore.configFile().getParent(), p.language);
            I18n.setLanguage(p.language);
        }
        refreshNow();
    }

    private void applyInterval(long seconds) {
        monitor.setRefreshInterval(seconds);
        nextRefreshEpoch = System.currentTimeMillis() + seconds * 1000;
        ConfigStore.AppConfig cfg = configStore.load();
        cfg.setRefreshIntervalSeconds((int) seconds);
        configStore.save(cfg);
        refreshStatusBar();
    }

    // ---------------------------------------------------------- spinner

    /** 简易旋转指示器。 */
    private static final class SpinnerIcon extends StackPane {
        SpinnerIcon() {
            javafx.scene.shape.SVGPath arc = new javafx.scene.shape.SVGPath();
            arc.setContent("M 8 1 A 7 7 0 0 1 15 8");
            arc.getStyleClass().add("spinner-arc");
            arc.setStrokeWidth(2.4);
            arc.setFill(null);
            arc.setStrokeLineCap(javafx.scene.shape.StrokeLineCap.ROUND);
            getChildren().add(arc);
            javafx.animation.RotateTransition rt =
                    new javafx.animation.RotateTransition(Duration.millis(700), this);
            rt.setByAngle(360);
            rt.setCycleCount(javafx.animation.Animation.INDEFINITE);
            rt.setInterpolator(javafx.animation.Interpolator.LINEAR);
            rt.play();
        }
    }
}
