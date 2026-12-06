package com.aibalance.ui;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

/**
 * 纯界面状态的持久化（当前只有悬浮球位置）。
 *
 * <p>与后端的 {@code config.json} 分开存放：{@code config.json} 的模型属于后端
 * （{@code model}/{@code service} 包），按项目约定前端不改动它；而悬浮球位置
 * 只是界面摆放，与账户配置无关，单独放一个轻量文件即可，
 * 也免得为了记一个坐标去动账户配置的结构。
 *
 * <p>文件位于应用数据目录（{@code {user.home}/.ai-balance-monitor/}），
 * 写入失败只记录日志，不影响功能。
 */
final class UiStateStore {

    /** 界面状态文件名（位于应用数据目录内）。 */
    private static final String FILE_NAME = "ui-state.properties";

    /** 悬浮球左上角 X 坐标键。 */
    private static final String KEY_BALL_X = "ball.x";

    /** 悬浮球左上角 Y 坐标键。 */
    private static final String KEY_BALL_Y = "ball.y";

    private UiStateStore() {
    }

    /** 保存悬浮球位置（球左上角的屏幕坐标）。 */
    static void saveBallPosition(Path dataDir, double x, double y) {
        if (dataDir == null) {
            return;
        }
        try {
            Files.createDirectories(dataDir);
            Path file = dataDir.resolve(FILE_NAME);
            Properties props = load(file);
            props.setProperty(KEY_BALL_X, Double.toString(x));
            props.setProperty(KEY_BALL_Y, Double.toString(y));
            try (OutputStream out = Files.newOutputStream(file)) {
                // Properties 以 ISO-8859-1 存储，注释用 ASCII，避免写成 Unicode 转义
                props.store(out, "AI Balance Monitor UI state");
            }
        } catch (Exception e) {
            System.err.println("UI_STATE_SAVE_FAIL: " + e);
        }
    }

    /** 读取悬浮球位置；没有记录或记录损坏时返回 {@code null}。 */
    static double[] loadBallPosition(Path dataDir) {
        if (dataDir == null) {
            return null;
        }
        Path file = dataDir.resolve(FILE_NAME);
        if (!Files.isRegularFile(file)) {
            return null;
        }
        try {
            Properties props = load(file);
            String xs = props.getProperty(KEY_BALL_X);
            String ys = props.getProperty(KEY_BALL_Y);
            if (xs == null || ys == null) {
                return null;
            }
            return new double[]{Double.parseDouble(xs), Double.parseDouble(ys)};
        } catch (Exception e) {
            System.err.println("UI_STATE_LOAD_FAIL: " + e);
            return null;
        }
    }

    /** 读取状态文件；不存在或读失败时返回空属性（按首次运行处理）。 */
    private static Properties load(Path file) {
        Properties props = new Properties();
        if (Files.isRegularFile(file)) {
            try (InputStream in = Files.newInputStream(file)) {
                props.load(in);
            } catch (IOException ignored) {
                // 读失败按空状态处理
            }
        }
        return props;
    }
}
