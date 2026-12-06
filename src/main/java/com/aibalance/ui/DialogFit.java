package com.aibalance.ui;

import javafx.application.Platform;
import javafx.scene.Scene;
import javafx.scene.control.DialogPane;
import javafx.scene.control.ScrollPane;
import javafx.geometry.Rectangle2D;
import javafx.scene.layout.Region;
import javafx.stage.Screen;
import javafx.stage.Window;

/**
 * 对话框滚动区自适应：视口高度跟随内容高度（受屏幕高度上限约束）。
 *
 * <p>内容不超高时完整显示、不出现滚动条；内容超高时在视口内滚动。
 * 对话框显示后内容高度变化（如切换服务导致表单行增减）时同步调整窗口高度，
 * 避免固定视口高度把表单下半部分裁掉、逼用户滚动才能看到「计费形式 / 状态」等行。
 */
final class DialogFit {

    /** 视口高度初始值：首帧布局后会被内容高度覆盖。 */
    private static final double INITIAL_VIEWPORT = 200;

    private DialogFit() {
    }

    /** 视口高度上限：给标题栏与窗口边距留出空间，小屏下不超出屏幕。 */
    static double viewportCap() {
        double screenH = Screen.getPrimary().getVisualBounds().getHeight();
        return Math.max(260, Math.min(520, screenH - 240));
    }

    /** 让滚动区视口高度跟随内容高度（上限 {@link #viewportCap()}），并在内容高度变化时同步窗口高度。 */
    static void fit(ScrollPane scroll, Region content) {
        double cap = viewportCap();
        double[] applied = {Math.min(INITIAL_VIEWPORT, cap)};
        scroll.setPrefViewportHeight(applied[0]);
        content.heightProperty().addListener((obs, oldV, newV) -> {
            double target = Math.min(cap, newV.doubleValue());
            double delta = target - applied[0];
            if (Math.abs(delta) < 1) {
                return;
            }
            applied[0] = target;
            scroll.setPrefViewportHeight(target);
            // 延到本次布局脉冲之后再调窗口：首帧布局发生在窗口显示之前，
            // 那一刻窗口尺寸还没确定（getHeight() 为 NaN），直接调整会被丢弃
            Platform.runLater(() -> resizeWindow(scroll));
        });
    }

    /**
     * 把窗口高度调到「对话框面板所需高度」。
     *
     * <p>按面板自身计算（面板所需高度 = 头部 + 内容视口 + 按钮栏 + 内边距），
     * 而不是手工累加滚动区高度——后者会漏掉按钮栏与内边距，导致底部内容被按钮栏压住。
     */
    private static void resizeWindow(ScrollPane scroll) {
        Scene scene = scroll.getScene();
        Window window = scene == null ? null : scene.getWindow();
        if (window == null || !window.isShowing()) {
            return;
        }
        if (!(scene.getRoot() instanceof DialogPane pane)) {
            return;
        }
        double paneHeight = pane.getHeight();
        double prefHeight = pane.prefHeight(-1);
        double winHeight = window.getHeight();
        if (Double.isNaN(paneHeight) || Double.isNaN(prefHeight) || Double.isNaN(winHeight)
                || paneHeight <= 0) {
            return;
        }
        // 多留 1px：窗口高度会被取整，内容比视口高出不到 1px 时也会冒出滚动条
        double desired = winHeight - paneHeight + prefHeight + 1;
        if (Math.abs(desired - winHeight) >= 1) {
            window.setHeight(desired);
        }
        // 变高后底部可能掉出屏幕可视区（对话框默认居中，只加高不动 Y 会向下溢出）：
        // 把窗口整体上移回可视区，同时保证顶部不低于可视区顶边
        Rectangle2D bounds = visualBoundsOf(window);
        if (bounds == null) {
            return;
        }
        double maxY = bounds.getMaxY() - window.getHeight();
        double minY = bounds.getMinY();
        double y = window.getY();
        if (y > maxY) {
            window.setY(maxY);
        } else if (y < minY) {
            window.setY(minY);
        }
    }

    /** 窗口所在屏幕的可视边界（含任务栏留白）；定位不到时回退主屏。 */
    private static Rectangle2D visualBoundsOf(Window window) {
        double cx = window.getX() + window.getWidth() / 2;
        double cy = window.getY() + window.getHeight() / 2;
        for (Screen screen : Screen.getScreens()) {
            Rectangle2D b = screen.getVisualBounds();
            if (b.contains(cx, cy)) {
                return b;
            }
        }
        return Screen.getPrimary().getVisualBounds();
    }
}
