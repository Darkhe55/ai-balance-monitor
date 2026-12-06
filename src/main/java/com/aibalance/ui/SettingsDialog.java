package com.aibalance.ui;

import com.aibalance.auth.GeminiOAuth;
import com.aibalance.i18n.I18n;
import com.aibalance.model.AccountConfig;
import com.aibalance.model.BillingMode;
import com.aibalance.model.ProviderId;
import com.aibalance.service.HttpSupport;
import javafx.beans.value.ChangeListener;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Cursor;
import javafx.scene.Node;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TextField;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.StackPane;
import javafx.stage.Window;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * 添加/编辑账户对话框。表单校验：名称必填；Key 必填；网关类服务 Base URL 必填。
 */
final class SettingsDialog {

    private SettingsDialog() {
    }

    static Optional<AccountConfig> showNew(Window owner, List<AccountConfig> existing, boolean light) {
        Form f = new Form(existing, null);
        Dialog<AccountConfig> dialog = build(f, owner, light);
        return dialog.showAndWait();
    }

    static Optional<AccountConfig> showEdit(Window owner, AccountConfig cfg, List<AccountConfig> existing, boolean light) {
        Form f = new Form(existing, cfg);
        Dialog<AccountConfig> dialog = build(f, owner, light);
        return dialog.showAndWait();
    }

    /** 无阻塞打开（供无头验证钩子使用）。 */
    static void showNewNonBlocking(Window owner, List<AccountConfig> existing, boolean light) {
        showNewNonBlocking(owner, existing, light, ProviderId.DEEPSEEK);
    }

    /** 无阻塞打开，指定表单默认服务（供无头验证钩子按需选择双计费厂商）。 */
    static void showNewNonBlocking(Window owner, List<AccountConfig> existing, boolean light,
                                   ProviderId defaultProvider) {
        Form f = new Form(existing, null);
        f.providerValue = defaultProvider;
        f.syncProviderButton();
        Dialog<AccountConfig> dialog = build(f, owner, light);
        dialog.show();
    }

    private static Dialog<AccountConfig> build(Form f, Window owner, boolean light) {
        f.light = light;
        Dialog<AccountConfig> dialog = new Dialog<>();
        dialog.initOwner(owner);
        dialog.setTitle(f.editing ? I18n.t("编辑账户") : I18n.t("添加账户"));
        dialog.getDialogPane().getStylesheets().add(
                SettingsDialog.class.getResource("/com/aibalance/ui/app.css").toExternalForm());
        if (light) {
            dialog.getDialogPane().getStylesheets().add(
                    SettingsDialog.class.getResource("/com/aibalance/ui/theme-light.css").toExternalForm());
        }
        dialog.getDialogPane().getStyleClass().add("settings-pane");

        ButtonType saveType = new ButtonType(I18n.t("保存"), ButtonBar.ButtonData.OK_DONE);
        ButtonType cancelType = new ButtonType(I18n.t("取消"), ButtonBar.ButtonData.CANCEL_CLOSE);
        dialog.getDialogPane().getButtonTypes().addAll(saveType, cancelType);

        GridPane grid = new GridPane();
        grid.setHgap(12);
        grid.setVgap(12);
        grid.setPadding(new Insets(18, 8, 8, 8));

        ColumnConstraints c0 = new ColumnConstraints();
        c0.setMinWidth(88);
        // 标签列按最长标签（云厂商 Secret 名称）留宽即可，过宽会挤压输入列
        c0.setPrefWidth(140);
        c0.setMaxWidth(190);
        ColumnConstraints c1 = new ColumnConstraints();
        c1.setHgrow(Priority.ALWAYS);
        grid.getColumnConstraints().addAll(c0, c1);

        int row = 0;

        Label l1 = new Label(I18n.t("服务"));
        l1.getStyleClass().add("form-label");
        f.providerButton.getStyleClass().add("provider-picker");
        f.providerButton.setMaxWidth(Double.MAX_VALUE);
        f.providerButton.setCursor(Cursor.HAND);
        f.providerButton.setTooltip(new Tooltip(I18n.t("从图标网格中选择服务商（国内 / 海外 / 第三方）")));
        f.providerButton.setOnAction(e -> {
            Optional<ProviderId> picked = ProviderPickerDialog.show(
                    f.providerButton.getScene().getWindow(), f.providerValue, light);
            picked.ifPresent(pid -> {
                f.providerValue = pid;
                f.syncProviderButton();
                f.onProviderChanged();
                f.afterProviderPick();
            });
        });
        grid.add(l1, 0, row);
        grid.add(f.providerButton, 1, row++);

        Label l2 = new Label(I18n.t("名称"));
        l2.getStyleClass().add("form-label");
        f.name.setPromptText(I18n.t("例如：%s", f.providerValue == null ? "" : f.providerValue.getNamePrompt()));
        grid.add(l2, 0, row);
        grid.add(f.name, 1, row++);

        Label l3 = new Label("API Key");
        l3.getStyleClass().add("form-label");
        f.keyLabel = l3;
        f.pf.setPromptText(I18n.t("sk-…（仅保存在本机）"));
        f.pf.setMaxWidth(Double.MAX_VALUE);
        f.tf.setPromptText(f.pf.getPromptText());
        f.tf.setMaxWidth(Double.MAX_VALUE);
        // 默认掩码显示（粘贴/输入后 Key 不直接暴露），点击「显示」可临时查看明文
        f.pf.setVisible(true);
        f.pf.setManaged(true);
        f.tf.setVisible(false);
        f.tf.setManaged(false);
        Button reveal = new Button(I18n.t("显示"));
        reveal.getStyleClass().add("button-ghost");
        reveal.setCursor(Cursor.HAND);
        reveal.setTooltip(new Tooltip(I18n.t("切换凭证明文与掩码显示（凭证始终仅保存在本机）")));
        reveal.setOnAction(e -> f.toggleReveal(reveal));
        StackPane keyStack = new StackPane(f.pf, f.tf);
        keyStack.setAlignment(Pos.CENTER_LEFT);
        StackPane.setMargin(f.pf, new Insets(0));
        HBox.setHgrow(keyStack, Priority.ALWAYS);
        keyStack.setMaxWidth(Double.MAX_VALUE);
        HBox keyBox = new HBox(8, keyStack, reveal);
        HBox.setHgrow(keyStack, Priority.ALWAYS);
        keyBox.setAlignment(Pos.CENTER_LEFT);
        grid.add(l3, 0, row);
        grid.add(keyBox, 1, row++);

        // AccessKey Secret：仅需双凭证的厂商（阿里云账单）显示，同样掩码 + 显示/隐藏切换
        Label lSecret = new Label("Secret");
        lSecret.getStyleClass().add("form-label");
        f.spf.setVisible(true);
        f.spf.setManaged(true);
        f.stf.setVisible(false);
        f.stf.setManaged(false);
        Button revealSecret = new Button(I18n.t("显示"));
        revealSecret.getStyleClass().add("button-ghost");
        revealSecret.setCursor(Cursor.HAND);
        revealSecret.setTooltip(new Tooltip(I18n.t("切换凭证明文与掩码显示（始终仅保存在本机）")));
        revealSecret.setOnAction(e -> f.toggleRevealSecret(revealSecret));
        StackPane secretStack = new StackPane(f.spf, f.stf);
        secretStack.setAlignment(Pos.CENTER_LEFT);
        secretStack.setMaxWidth(Double.MAX_VALUE);
        HBox secretBox = new HBox(8, secretStack, revealSecret);
        HBox.setHgrow(secretStack, Priority.ALWAYS);
        secretBox.setAlignment(Pos.CENTER_LEFT);
        f.secretLabel = lSecret;
        f.secretBox = secretBox;
        grid.add(lSecret, 0, row);
        grid.add(secretBox, 1, row++);

        // Gemini Cloud 账单专用：浏览器 OAuth 一键授权（自动填充 Access Token + Refresh Token）
        Label lOauth = new Label(I18n.t("OAuth 授权"));
        lOauth.getStyleClass().add("form-label");
        f.oauthButton.getStyleClass().add("button-primary");
        f.oauthButton.setMaxWidth(Double.MAX_VALUE);
        f.oauthButton.setCursor(Cursor.HAND);
        f.oauthButton.setTooltip(new Tooltip(I18n.t("打开 Google 授权页登录账号，自动填充访问令牌与刷新令牌。"
                + "需先开通 Billing Budget API。自定义 Client 可在「附加参数」填 client_id=xxx; client_secret=xxx。")));
        f.oauthButton.setOnAction(e -> f.startOAuth());
        f.oauthLabel = lOauth;
        f.oauthButton.setVisible(false);
        f.oauthButton.setManaged(false);
        lOauth.setVisible(false);
        lOauth.setManaged(false);
        grid.add(lOauth, 0, row);
        grid.add(f.oauthButton, 1, row++);

        Label l4 = new Label("Base URL");
        l4.getStyleClass().add("form-label");
        f.baseUrl.setMaxWidth(Double.MAX_VALUE);
        grid.add(l4, 0, row);
        grid.add(f.baseUrl, 1, row++);
        f.baseUrlRow = row - 1;
        f.baseUrlLabel = l4;

        // 附加参数：仅需额外参数的厂商（xAI 的 team_id=xxx）显示
        Label lExtra = new Label(I18n.t("附加参数"));
        lExtra.getStyleClass().add("form-label");
        f.extraParams.setMaxWidth(Double.MAX_VALUE);
        f.extraParams.setPromptText("team_id=xxx; key=value");
        grid.add(lExtra, 0, row);
        grid.add(f.extraParams, 1, row++);
        f.extraLabel = lExtra;
        f.extraParams.setVisible(false);
        f.extraParams.setManaged(false);

        // Qoder 专用：org_id 和 member_id 独立输入框
        Label lOrgId = new Label(I18n.t("组织 ID"));
        lOrgId.getStyleClass().add("form-label");
        f.orgIdField.setMaxWidth(Double.MAX_VALUE);
        f.orgIdField.setPromptText("org_xxx");
        grid.add(lOrgId, 0, row);
        grid.add(f.orgIdField, 1, row++);
        f.orgIdLabel = lOrgId;
        f.orgIdField.setVisible(false);
        f.orgIdField.setManaged(false);

        Label lMemberId = new Label(I18n.t("成员 ID"));
        lMemberId.getStyleClass().add("form-label");
        f.memberIdField.setMaxWidth(Double.MAX_VALUE);
        f.memberIdField.setPromptText("member_xxx");
        grid.add(lMemberId, 0, row);
        grid.add(f.memberIdField, 1, row++);
        f.memberIdLabel = lMemberId;
        f.memberIdField.setVisible(false);
        f.memberIdField.setManaged(false);

        Label lBilling = new Label(I18n.t("计费形式"));        lBilling.getStyleClass().add("form-label");
        f.billingModeBox = new ComboBox<>();
        f.billingModeBox.setMaxWidth(Double.MAX_VALUE);
        f.billingModeBox.setConverter(new javafx.util.StringConverter<>() {
            @Override
            public String toString(com.aibalance.model.BillingMode m) {
                return m == null ? "" : m.getLabel();
            }

            @Override
            public com.aibalance.model.BillingMode fromString(String s) {
                return null;
            }
        });
        f.billingModeBox.setTooltip(new Tooltip(I18n.t("同一厂商可能同时存在按量付费与订阅套餐两种计费，Key 相互独立；选择与你的 Key 匹配的方式")));
        f.billingModeBox.setOnAction(e -> f.onBillingModeChanged());
        f.billingValue = new Label();
        f.billingValue.getStyleClass().add("form-value");
        f.billingValue.setWrapText(true);
        f.billingValue.setMaxWidth(Double.MAX_VALUE);
        StackPane billingStack = new StackPane(f.billingModeBox, f.billingValue);
        billingStack.setAlignment(Pos.CENTER_LEFT);
        billingStack.setMaxWidth(Double.MAX_VALUE);
        grid.add(lBilling, 0, row);
        grid.add(billingStack, 1, row++);

        Label l5 = new Label(I18n.t("状态"));
        l5.getStyleClass().add("form-label");
        f.enabled.setText(I18n.t("启用该账户（参与自动刷新）"));
        grid.add(l5, 0, row);
        grid.add(f.enabled, 1, row++);

        Label hint = new Label();
        hint.getStyleClass().add("form-hint");
        hint.setWrapText(true);
        // 描述文本可很长（如云厂商授权说明）：必须限制宽度让 wrap 生效，
        // 否则 Label 的 pref 宽度按“单行完整文本”计算，会把整个对话框撑到占满/超出屏幕
        hint.setMaxWidth(Double.MAX_VALUE);
        f.hint = hint;
        grid.add(hint, 0, row, 2, 1);

        // 表单包进滚动区：限制视口高度，内容超高时在框内滚动，避免小屏/高 DPI 下信息超出屏幕
        ScrollPane scroll = new ScrollPane(grid);
        scroll.setFitToWidth(true);
        scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        scroll.setVbarPolicy(ScrollPane.ScrollBarPolicy.AS_NEEDED);
        scroll.getStyleClass().add("dialog-scroll");

        dialog.getDialogPane().setContent(scroll);
        // 视口高度跟随表单内容（上限受屏幕高度约束）：常见表单完整显示、不出现滚动条；
        // 切换服务导致行增减时同步调整窗口高度，避免下半部分被裁掉
        DialogFit.fit(scroll, grid);
        dialog.setResizable(true);
        // 宽度上限：防止长内容/高 DPI 下对话框占满或超出屏幕；预设舒适宽度
        dialog.getDialogPane().setPrefWidth(560);
        dialog.getDialogPane().setMinWidth(420);
        dialog.getDialogPane().setMaxWidth(720);
        f.onProviderChanged();
        f.registerValidation(dialog.getDialogPane().lookupButton(saveType));
        Button saveBtn = (Button) dialog.getDialogPane().lookupButton(saveType);
        saveBtn.getStyleClass().add("button-primary");
        Button cancelBtn = (Button) dialog.getDialogPane().lookupButton(cancelType);
        cancelBtn.getStyleClass().add("button-ghost");

        dialog.setResultConverter(bt -> bt == saveType ? f.buildResult() : null);
        return dialog;
    }

    /** 表单状态与校验。 */
    private static final class Form {
        /** 当前主题（弹层需要与主界面保持一致的明暗样式）。 */
        boolean light;
        ProviderId providerValue;
        BillingMode billingModeValue;
        ComboBox<BillingMode> billingModeBox;
        final Button providerButton = new Button();
        final TextField name = new TextField();
        final PasswordField pf = new PasswordField();
        final TextField tf = new TextField();
        final PasswordField spf = new PasswordField();
        final TextField stf = new TextField();
        final TextField baseUrl = new TextField();
        final TextField extraParams = new TextField();
        final TextField orgIdField = new TextField();
        final TextField memberIdField = new TextField();
        Label extraLabel;
        Label orgIdLabel;
        Label memberIdLabel;
        final CheckBox enabled = new CheckBox();
        Label hint;
        Label billingValue;
        Label secretLabel;
        HBox secretBox;
        Label keyLabel;
        Label baseUrlLabel;
        int baseUrlRow;
        Label oauthLabel;
        final Button oauthButton = new Button(I18n.t("通过 Google 浏览器授权"));
        ProviderId prevPid;
        final boolean editing;
        final String editId;
        final List<AccountConfig> existing;
        /** 保存按钮（由 build 注入），picker 选择后需刷新校验状态 */
        Node saveNode;

        Form(List<AccountConfig> existing, AccountConfig editTarget) {
            this.existing = existing;
            this.editing = editTarget != null;
            this.editId = editTarget == null ? null : editTarget.getId();
            if (editing) {
                providerValue = editTarget.getProviderId();
                name.setText(editTarget.getName());
                String key = editTarget.getApiKey();
                pf.setText(key == null ? "" : key);
                tf.setText(key == null ? "" : key);
                String secret = editTarget.getSecret();
                spf.setText(secret == null ? "" : secret);
                stf.setText(secret == null ? "" : secret);
                baseUrl.setText(editTarget.getBaseUrl() == null ? "" : editTarget.getBaseUrl());
                extraParams.setText(editTarget.getExtraParams() == null ? "" : editTarget.getExtraParams());
                // Qoder：从 extraParams 解析 org_id / member_id 填到专用框
                String extra = editTarget.getExtraParams();
                if (extra != null && !extra.isBlank()) {
                    editTarget.setExtraParams(extra);
                    java.util.Map<String, String> map = editTarget.parseExtraParams();
                    orgIdField.setText(map.getOrDefault("org_id", ""));
                    memberIdField.setText(map.getOrDefault("member_id", ""));
                }
                enabled.setSelected(editTarget.isEnabled());
                // 编辑时沿用已保存的计费形态；缺失时按厂商默认
                String saved = editTarget.getBillingMode();
                if (saved != null && !saved.isBlank()) {
                    try {
                        billingModeValue = BillingMode.valueOf(saved);
                    } catch (IllegalArgumentException ignored) {
                        billingModeValue = null;
                    }
                }
            } else {
                providerValue = ProviderId.DEEPSEEK;
                enabled.setSelected(true);
            }
            syncProviderButton();
        }

        /** 服务按钮文本与当前值同步。 */
        void syncProviderButton() {
            if (providerValue == null) {
                providerButton.setText(I18n.t("选择服务…"));
                return;
            }
            providerButton.setText(providerValue.getDisplayName() + "  ▾");
        }

        /** picker 选择服务后刷新保存按钮可用状态。 */
        void afterProviderPick() {
            if (saveNode != null) {
                saveNode.setDisable(!valid());
            }
        }

        void onProviderChanged() {
            ProviderId pid = providerValue;
            ProviderId prev = prevPid;
            prevPid = pid;
            // 所有服务均显示 Base URL：预填官方默认地址，可手动修改；无默认域名的入口必填。
            // 旧配置兼容：阿里云百炼入口该字段早期语义是地域（如 cn-beijing），旧值仍可原样保留使用。
            if (baseUrlLabel != null) {
                baseUrlLabel.setText("Base URL");
            }
            if (pid != null) {
                String text = baseUrl.getText();
                boolean untouched = text == null || text.isBlank()
                        || (prev != null && text.strip().equals(prev.getDefaultBaseUrl()));
                if (untouched) {
                    baseUrl.setText(pid.getDefaultBaseUrl());
                }
                baseUrl.setPromptText(pid.hasDefaultBaseUrl()
                        ? I18n.t("默认 %s，可修改", pid.getDefaultBaseUrl())
                        : I18n.t("无官方默认域名，必填（https://…）"));
            }
            if (hint != null) {
                hint.setText(pid == null ? "" : pid.getDescription());
            }
            boolean needSecret = pid != null && needsSecret(pid);
            if (secretLabel != null && secretBox != null) {
                // 云签名厂商的 Secret 行标签随厂商切换（AccessKey Secret / SecretKey / Secret Access Key）
                secretLabel.setText(pid == null ? "Secret" : pid.getSecretFieldLabel());
                secretLabel.setVisible(needSecret);
                secretLabel.setManaged(needSecret);
                secretBox.setVisible(needSecret);
                secretBox.setManaged(needSecret);
            }
            // 凭证字段 1 标签随厂商切换（API Key / AccessKey ID / SecretId），避免把云凭证误填为模型调用 Key
            if (keyLabel != null) {
                keyLabel.setText(pid == null ? "API Key" : pid.getKeyFieldLabel());
            }
            if (pid != null) {
                String kp = pid.getKeyPrompt();
                pf.setPromptText(kp);
                tf.setPromptText(kp);
                String sp = pid.getSecretPrompt();
                spf.setPromptText(sp == null ? "" : sp);
                stf.setPromptText(sp == null ? "" : sp);
            }
            boolean isQoder = pid == ProviderId.QODER_CN || pid == ProviderId.QODER_INTL;
            boolean isGeminiBilling = pid == ProviderId.GEMINI_BILLING;
            boolean needExtra = pid == ProviderId.XAI || pid == ProviderId.FIREWORKS || isGeminiBilling;
            if (extraLabel != null && extraParams != null) {
                extraLabel.setVisible(needExtra);
                extraLabel.setManaged(needExtra);
                extraParams.setVisible(needExtra);
                extraParams.setManaged(needExtra);
                if (pid == ProviderId.XAI) {
                    extraParams.setPromptText("team_id=xxx");
                } else if (pid == ProviderId.FIREWORKS) {
                    extraParams.setPromptText(I18n.t("account_id=xxx（Fireworks 账户 ID）"));
                } else if (isGeminiBilling) {
                    extraParams.setPromptText(I18n.t("client_id=xxx; client_secret=xxx（可选，默认用内置占位 Client）"));
                }
            }
            // Gemini Cloud 账单：显示浏览器 OAuth 一键授权按钮
            if (oauthLabel != null && oauthButton != null) {
                oauthLabel.setVisible(isGeminiBilling);
                oauthLabel.setManaged(isGeminiBilling);
                oauthButton.setVisible(isGeminiBilling);
                oauthButton.setManaged(isGeminiBilling);
            }
            // Qoder 专用：显示 org_id 和 member_id 独立输入框
            boolean showQoderFields = isQoder;
            if (orgIdLabel != null && orgIdField != null) {
                orgIdLabel.setVisible(showQoderFields);
                orgIdLabel.setManaged(showQoderFields);
                orgIdField.setVisible(showQoderFields);
                orgIdField.setManaged(showQoderFields);
            }
            if (memberIdLabel != null && memberIdField != null) {
                memberIdLabel.setVisible(showQoderFields);
                memberIdLabel.setManaged(showQoderFields);
                memberIdField.setVisible(showQoderFields);
                memberIdField.setManaged(showQoderFields);
            }
            if (billingValue != null) {
                syncBillingControl();
            }
            if (name.getText() == null || name.getText().isBlank()) {
                name.setPromptText(pid == null ? "" : I18n.t("例如：%s", pid.getNamePrompt()));
            }
        }

        /** 按厂商填充计费形态控件：双计费厂商显示下拉，单一计费厂商固定显示标注。 */
        void syncBillingControl() {
            ProviderId pid = providerValue;
            if (pid == null) {
                if (billingModeBox != null) {
                    billingModeBox.getItems().clear();
                    billingModeBox.setVisible(false);
                    billingModeBox.setManaged(false);
                    billingValue.setText("");
                    billingValue.setVisible(true);
                    billingValue.setManaged(true);
                }
                return;
            }
            if (billingModeBox == null) {
                return;
            }
            if (pid.hasDualBilling()) {
                billingValue.setVisible(false);
                billingValue.setManaged(false);
                billingModeBox.setVisible(true);
                billingModeBox.setManaged(true);
                billingModeBox.getItems().setAll(pid.getSupportedBillingModes());
                BillingMode current = billingModeValue;
                boolean contains = false;
                for (BillingMode m : pid.getSupportedBillingModes()) {
                    if (m == current) {
                        contains = true;
                        break;
                    }
                }
                if (!contains) {
                    current = pid.getDefaultBillingMode();
                }
                billingModeValue = current;
                billingModeBox.setValue(current);
                billingModeBox.setPromptText(current == null ? "" : current.getLabel());
            } else {
                billingModeBox.setVisible(false);
                billingModeBox.setManaged(false);
                billingValue.setVisible(true);
                billingValue.setManaged(true);
                billingValue.setText(pid.getBillingModeLabel());
                billingModeValue = pid.getSupportedBillingModes()[0];
            }
        }

        /** 计费形态下拉切换后：记录选择并更新提示。 */
        void onBillingModeChanged() {
            BillingMode m = billingModeBox == null ? null : billingModeBox.getValue();
            if (m != null) {
                billingModeValue = m;
            }
            if (billingModeBox != null && m != null) {
                billingModeBox.setTooltip(new Tooltip(m.getDescription()));
            }
        }

        void registerValidation(Node save) {
            saveNode = save;
            ChangeListener<String> l = (ob, o, n) -> save.setDisable(!valid());
            name.textProperty().addListener(l);
            pf.textProperty().addListener(l);
            tf.textProperty().addListener(l);
            spf.textProperty().addListener(l);
            stf.textProperty().addListener(l);
            baseUrl.textProperty().addListener(l);
            extraParams.textProperty().addListener(l);
        }

        boolean valid() {
            ProviderId pid = providerValue;
            if (pid == null || name.getText() == null || name.getText().isBlank()) {
                return false;
            }
            if (keyText().isBlank()) {
                return false;
            }
            // 双凭证厂商（云签名接口）Secret 必填；Gemini 账单的 Refresh Token 可选（兼容仅手动令牌的旧配置）
            if (pid != null && needsSecret(pid) && pid != ProviderId.GEMINI_BILLING
                    && secretText().isBlank()) {
                return false;
            }
            // 无官方默认域名的服务（网关/百炼）Base URL 必填；其余允许留空（使用默认）
            if (!pid.hasDefaultBaseUrl()
                    && (baseUrl.getText() == null || baseUrl.getText().isBlank())) {
                return false;
            }
            return true;
        }

        String keyText() {
            return tf.isVisible() ? tf.getText() : pf.getText();
        }

        String secretText() {
            return stf.isVisible() ? stf.getText() : spf.getText();
        }

        void toggleReveal(Button b) {
            boolean reveal = !tf.isVisible();
            tf.setVisible(reveal);
            tf.setManaged(reveal);
            pf.setVisible(!reveal);
            pf.setManaged(!reveal);
            if (reveal) {
                tf.setText(pf.getText());
            } else {
                pf.setText(tf.getText());
            }
            b.setText(reveal ? I18n.t("隐藏") : I18n.t("显示"));
        }

        void toggleRevealSecret(Button b) {
            boolean reveal = !stf.isVisible();
            stf.setVisible(reveal);
            stf.setManaged(reveal);
            spf.setVisible(!reveal);
            spf.setManaged(!reveal);
            if (reveal) {
                stf.setText(spf.getText());
            } else {
                spf.setText(stf.getText());
            }
            b.setText(reveal ? I18n.t("隐藏") : I18n.t("显示"));
        }

        AccountConfig buildResult() {
            ProviderId pid = providerValue;
            AccountConfig cfg = editing ? findExisting() : new AccountConfig();
            if (cfg.getId() == null) {
                cfg.setId(UUID.randomUUID().toString());
            }
            cfg.setProviderId(pid);
            cfg.setName(name.getText().strip());
            cfg.setApiKey(keyText().strip());
            cfg.setSecret(needsSecret(pid) ? secretText().strip() : null);
            cfg.setBaseUrl(baseUrl.getText() == null ? "" : baseUrl.getText().strip());
            cfg.setBillingMode(billingModeValue == null ? null : billingModeValue.name());
            cfg.setEnabled(enabled.isSelected());
            cfg.setExtraParams((pid == ProviderId.XAI)
                    ? (extraParams.getText() == null ? "" : extraParams.getText().strip())
                    : (pid == ProviderId.QODER_CN || pid == ProviderId.QODER_INTL)
                        ? buildQoderExtraParams()
                        : (pid == ProviderId.GEMINI_BILLING)
                            ? (extraParams.getText() == null ? "" : extraParams.getText().strip())
                            : null);
            return cfg;
        }

        /** Qoder 专用：把 org_id 和 member_id 拼成 extraParams 格式。 */
        private String buildQoderExtraParams() {
            StringBuilder sb = new StringBuilder();
            String org = orgIdField.getText() == null ? "" : orgIdField.getText().strip();
            String member = memberIdField.getText() == null ? "" : memberIdField.getText().strip();
            if (!org.isBlank()) sb.append("org_id=").append(org);
            if (!member.isBlank()) {
                if (sb.length() > 0) sb.append("; ");
                sb.append("member_id=").append(member);
            }
            return sb.toString();
        }

        /** 启动浏览器 OAuth 授权（后台线程，避免阻塞 UI），成功后填充令牌字段。 */
        void startOAuth() {
            oauthButton.setDisable(true);
            oauthButton.setText(I18n.t("等待浏览器授权…"));
            String clientId = extraParam("client_id");
            if (clientId == null || clientId.isBlank()) {
                clientId = GeminiOAuth.CLIENT_ID;
            }
            String clientSecret = extraParam("client_secret");
            if (clientSecret == null) {
                clientSecret = GeminiOAuth.CLIENT_SECRET;
            }
            final String cid = clientId;
            final String cs = clientSecret;
            Thread t = new Thread(() -> {
                try {
                    HttpSupport http = new HttpSupport();
                    GeminiOAuth.TokenResult result = GeminiOAuth.authorize(http, cid, cs);
                    javafx.application.Platform.runLater(() -> {
                        if (result.accessToken() != null) {
                            pf.setText(result.accessToken());
                            tf.setText(result.accessToken());
                        }
                        if (result.refreshToken() != null && !result.refreshToken().isBlank()) {
                            spf.setText(result.refreshToken());
                            stf.setText(result.refreshToken());
                        }
                        oauthButton.setDisable(false);
                        oauthButton.setText(I18n.t("通过 Google 浏览器授权"));
                    });
                } catch (Exception ex) {
                    javafx.application.Platform.runLater(() -> {
                        oauthButton.setDisable(false);
                        oauthButton.setText(I18n.t("通过 Google 浏览器授权"));
                        Alert alert = new Alert(Alert.AlertType.ERROR,
                                I18n.t("OAuth 授权失败：%s", ex.getMessage()), ButtonType.OK);
                        alert.setTitle(I18n.t("OAuth 授权失败"));
                        // 裸 Alert 默认走 Modena 白底皮肤：统一挂主界面主题
                        DialogTheme.apply(alert.getDialogPane(), light, "alert-pane");
                        alert.showAndWait();
                    });
                }
            }, "gemini-oauth");
            t.setDaemon(true);
            t.start();
        }

        /** 从附加参数文本框解析指定 key 的值（支持 ; 与；分隔）。 */
        private String extraParam(String key) {
            String text = extraParams.getText();
            if (text == null || text.isBlank()) {
                return null;
            }
            for (String part : text.split("[;；]")) {
                int eq = part.indexOf('=');
                if (eq > 0 && part.substring(0, eq).trim().equalsIgnoreCase(key)) {
                    return part.substring(eq + 1).trim();
                }
            }
            return null;
        }

        /** 需要双凭证（云签名接口）的厂商。 */
        @SuppressWarnings("deprecation") // 旧百炼入口枚举仅用于兼容旧配置迁移
        static boolean needsSecret(ProviderId pid) {
            return pid == ProviderId.BAILIAN_ACCOUNT || pid == ProviderId.BAILIAN_ACCOUNT_INTL
                    || pid == ProviderId.BAILIAN_BILLING
                    || pid == ProviderId.QWEN_ACCOUNT || pid == ProviderId.BAILIAN_TOKENPLAN
                    || pid == ProviderId.VOLCENGINE || pid == ProviderId.TENCENT || pid == ProviderId.BAIDU
                    || pid == ProviderId.GEMINI_BILLING;
        }

        private AccountConfig findExisting() {
            for (AccountConfig a : existing) {
                if (a.getId().equals(editId)) {
                    return a;
                }
            }
            return new AccountConfig();
        }
    }
}
