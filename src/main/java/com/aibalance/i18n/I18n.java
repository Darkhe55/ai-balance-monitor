package com.aibalance.i18n;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.MissingResourceException;
import java.util.PropertyResourceBundle;
import java.util.ResourceBundle;

/**
 * 界面文案的多语言支持。
 *
 * <p>设计要点：以「中文原文」作为键，英文包里给出对应译文；中文语言下恒等返回。
 * 因此新增文案只需在英文包里补一条译文，漏译时自动回落中文，不会出现空白或异常。
 *
 * <p>译文按模块拆成多个包（core / model / forms），各自维护、互不冲突；
 * 查找时按顺序合并，先命中的生效。键与值都用 UTF-8 读取（properties 默认的
 * ISO-8859-1 会把中文键读成乱码）。
 */
public final class I18n {

    /** 语言代码：简体中文。 */
    public static final String LANG_ZH = "zh";

    /** 语言代码：英文。 */
    public static final String LANG_EN = "en";

    /** 译文包基名（不含语言后缀），按顺序查找。 */
    private static final String[] BUNDLE_BASES = {
            "com.aibalance.i18n.core",
            "com.aibalance.i18n.model",
            "com.aibalance.i18n.forms",
            "com.aibalance.i18n.app",
    };

    /** 以 UTF-8 读取 properties 文件。 */
    private static final ResourceBundle.Control UTF8_CONTROL = new ResourceBundle.Control() {
        @Override
        public ResourceBundle newBundle(String baseName, Locale locale, String format,
                                        ClassLoader loader, boolean reload) throws IOException {
            String resource = toResourceName(toBundleName(baseName, locale), "properties");
            InputStream in = loader.getResourceAsStream(resource);
            if (in == null) {
                return null;
            }
            try (Reader reader = new InputStreamReader(in, StandardCharsets.UTF_8)) {
                return new PropertyResourceBundle(reader);
            }
        }
    };

    private static volatile String language = LANG_ZH;

    /** 当前语言的译文表（中文下为空表，查找即回落中文）。 */
    private static volatile Map<String, String> table = Map.of();

    private static final List<Runnable> listeners = new ArrayList<>();

    private I18n() {
    }

    /** 翻译一段文案；没有对应译文时原样返回中文原文。 */
    public static String t(String zh) {
        if (zh == null) {
            return null;
        }
        String v = table.get(zh);
        return v == null ? zh : v;
    }

    /** 翻译后按 {@link String#format} 填充占位符。 */
    public static String t(String zh, Object... args) {
        return String.format(t(zh), args);
    }

    /** 当前语言代码。 */
    public static String language() {
        return language;
    }

    /** 当前是否为英文界面。 */
    public static boolean isEnglish() {
        return LANG_EN.equals(language);
    }

    /** 语言在设置下拉列表里的展示名（用各自语言写，方便用户认出自己的语言）。 */
    public static String displayName(String lang) {
        return LANG_EN.equals(lang) ? "English" : "简体中文";
    }

    /**
     * 切换语言并通知监听者。
     *
     * <p>调用方需在 JavaFX 线程上调用：监听者会直接重建/重绘界面文本。
     * 语言未变化时不触发通知，避免无谓重绘。
     */
    public static void setLanguage(String lang) {
        String target = LANG_EN.equals(lang) ? LANG_EN : LANG_ZH;
        if (target.equals(language)) {
            return;
        }
        language = target;
        table = loadTable(target);
        for (Runnable listener : new ArrayList<>(listeners)) {
            listener.run();
        }
    }

    /** 注册语言变化监听（立即生效于之后的 {@link #setLanguage}）。 */
    public static void addListener(Runnable listener) {
        if (listener != null) {
            listeners.add(listener);
        }
    }

    /** 取消语言变化监听。 */
    public static void removeListener(Runnable listener) {
        listeners.remove(listener);
    }

    /** 载入指定语言的译文表；中文返回空表（恒等回落）。 */
    private static Map<String, String> loadTable(String lang) {
        if (!LANG_EN.equals(lang)) {
            return Map.of();
        }
        Map<String, String> merged = new HashMap<>();
        ClassLoader loader = I18n.class.getClassLoader();
        for (String base : BUNDLE_BASES) {
            try {
                ResourceBundle bundle = ResourceBundle.getBundle(base, Locale.ENGLISH, loader, UTF8_CONTROL);
                for (String key : bundle.keySet()) {
                    merged.putIfAbsent(key, bundle.getString(key));
                }
            } catch (MissingResourceException ignored) {
                // 该模块暂未提供译文：按缺省回落中文处理
            }
        }
        return Map.copyOf(merged);
    }
}
