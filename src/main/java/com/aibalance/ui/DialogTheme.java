package com.aibalance.ui;

import javafx.scene.control.DialogPane;

/**
 * 弹层统一主题：给 {@code Alert} / {@code Dialog} 的 {@link DialogPane} 挂上与主界面一致的样式表。
 *
 * <p>弹层是独立场景，默认走 Modena 皮肤（白底、渐变头部条带、亮色位图图标），
 * 与主界面的明暗主题不一致。所有弹层都应经由这里统一挂载，
 * 再按需追加各自的版式类（如 {@code confirm-pane} / {@code alert-pane}）。
 */
final class DialogTheme {

    private DialogTheme() {
    }

    /**
     * 挂载主题样式表并追加版式类。
     *
     * @param pane         弹层的 DialogPane
     * @param light        是否亮色主题（追加 theme-light.css）
     * @param extraClasses 追加的版式类名（已存在则跳过）
     */
    static void apply(DialogPane pane, boolean light, String... extraClasses) {
        if (pane == null) {
            return;
        }
        String base = DialogTheme.class.getResource("/com/aibalance/ui/app.css").toExternalForm();
        if (!pane.getStylesheets().contains(base)) {
            pane.getStylesheets().add(base);
        }
        if (light) {
            String lightCss = DialogTheme.class.getResource("/com/aibalance/ui/theme-light.css")
                    .toExternalForm();
            if (!pane.getStylesheets().contains(lightCss)) {
                pane.getStylesheets().add(lightCss);
            }
        }
        if (!pane.getStyleClass().contains("aib-dialog")) {
            pane.getStyleClass().add("aib-dialog");
        }
        for (String cls : extraClasses) {
            if (cls != null && !cls.isBlank() && !pane.getStyleClass().contains(cls)) {
                pane.getStyleClass().add(cls);
            }
        }
    }
}
