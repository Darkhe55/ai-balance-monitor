package com.aibalance.ui;

import javafx.scene.text.Font;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.zip.DataFormatException;
import java.util.zip.Inflater;

/**
 * 内嵌 Geist Sans 字重的加载器。
 *
 * <p><b>为什么需要转换</b>：JavaFX 加载字体有三条路径，实测行为差异很大——
 * <ul>
 *   <li>完整 JDK：{@code file:} / {@code jar:} URL 与 InputStream 三条路径都能加载 WOFF；</li>
 *   <li>打包后的精简运行时：只有「真实文件 + {@code file:} URL」这一条路径可用，
 *       {@code jar:} URL、InputStream 都会失败（前者无法直接喂给字体引擎，
 *       后者需要写临时文件，而精简运行时/受限机器上临时目录往往不可写）。</li>
 * </ul>
 * 而打包产物里字体是随 jar 一起分发的（{@code jar:} URL），因此「源码运行字体正常、
 * 打包后回落系统字体」。
 *
 * <p><b>做法</b>：在内存里把 WOFF 还原成标准 sfnt(TTF)，写到应用数据目录
 * （{@code {user.home}/.ai-balance-monitor/fonts}），再用 {@code file:} URL 注册。
 * TTF 是所有环境都支持的格式，转换后打包运行时也能正常加载。
 *
 * <p>该类只做前端资源装载，不触碰配置与业务逻辑。
 */
final class FontLoader {

    /** 内嵌字体资源目录。 */
    private static final String FONT_RESOURCE_DIR = "/com/aibalance/ui/fonts/";

    /** 资源文件名模板：{@code geist-sans-latin-<字重>-normal.woff}。 */
    private static final String FONT_FILE_PREFIX = "geist-sans-latin-";

    /** 资源文件名后缀。 */
    private static final String FONT_FILE_SUFFIX = "-normal.woff";

    /** 需要注册的字重。 */
    private static final String[] WEIGHTS = {"400", "500", "600", "700", "800"};

    /** WOFF1 文件签名 'wOFF'。 */
    private static final int WOFF_SIGNATURE = 0x774F4646;

    /** sfnt 目录里 'head' 表的 tag。 */
    private static final int HEAD_TAG = 0x68656164;

    /** 整个字体的 magic checksum（用于回填 head.checkSumAdjustment）。 */
    private static final int FONT_MAGIC_CHECKSUM = 0xB1B0AFBA;

    private FontLoader() {
    }

    /**
     * 注册内嵌 Geist Sans 各字重。
     *
     * @param dataDir 应用数据目录（通常为 {@code {user.home}/.ai-balance-monitor}）；
     *                为 {@code null} 时退化为直接走 InputStream 加载
     */
    static void loadGeistFonts(Path dataDir) {
        for (String weight : WEIGHTS) {
            try {
                byte[] woff = readResource(FONT_RESOURCE_DIR + FONT_FILE_PREFIX + weight + FONT_FILE_SUFFIX);
                if (woff == null) {
                    continue;
                }
                byte[] ttf = woffToTtf(woff);
                Font font = register(dataDir, weight, ttf);
                if (font == null) {
                    System.err.println("FONT_LOAD_FAIL " + weight);
                }
            } catch (Throwable t) {
                System.err.println("FONT_LOAD_FAIL " + weight + ": " + t);
            }
        }
    }

    /**
     * 注册单个字重：优先用「落盘 + file: URL」（打包运行时唯一可用路径），
     * 失败时退化为 InputStream（依赖可写临时目录）。
     */
    private static Font register(Path dataDir, String weight, byte[] ttf) {
        if (dataDir != null) {
            try {
                Path file = writeFontFile(dataDir, weight, ttf);
                Font font = Font.loadFont(file.toUri().toString(), 14);
                if (font != null) {
                    return font;
                }
            } catch (Throwable t) {
                System.err.println("FONT_FILE_LOAD_FAIL " + weight + ": " + t);
            }
        }
        try (InputStream in = new ByteArrayInputStream(ttf)) {
            return Font.loadFont(in, 14);
        } catch (Throwable t) {
            System.err.println("FONT_STREAM_LOAD_FAIL " + weight + ": " + t);
            return null;
        }
    }

    /** 把 TTF 写入应用数据目录（已存在且大小一致则复用）。 */
    private static Path writeFontFile(Path dataDir, String weight, byte[] ttf) throws IOException {
        Path dir = dataDir.resolve("fonts");
        Files.createDirectories(dir);
        Path file = dir.resolve("geist-sans-latin-" + weight + ".ttf");
        if (!Files.exists(file) || Files.size(file) != ttf.length) {
            // 临时文件名带进程号：多实例同时首次启动时不会互相覆盖
            Path tmp = dir.resolve(file.getFileName() + "." + ProcessHandle.current().pid() + ".tmp");
            Files.write(tmp, ttf);
            Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
        }
        return file;
    }

    /** 读取 classpath 资源为字节数组。 */
    private static byte[] readResource(String name) throws IOException {
        try (InputStream in = FontLoader.class.getResourceAsStream(name)) {
            if (in == null) {
                return null;
            }
            return in.readAllBytes();
        }
    }

    /**
     * WOFF1 → 标准 sfnt(TTF) 转换。
     *
     * <p>WOFF1 只是把 sfnt 的各张表用 zlib 压起来并加了一张目录表；
     * 这里解压各表、按 tag 升序重建 sfnt 目录，并回填 {@code head.checkSumAdjustment}。
     */
    static byte[] woffToTtf(byte[] woff) throws IOException {
        ByteBuffer bb = ByteBuffer.wrap(woff).order(ByteOrder.BIG_ENDIAN);
        if (bb.remaining() < 44) {
            throw new IOException("WOFF 文件过短");
        }
        if (bb.getInt() != WOFF_SIGNATURE) {
            throw new IOException("不是合法的 WOFF 字体");
        }
        int flavor = bb.getInt();
        bb.getInt();                                 // length
        int numTables = bb.getShort() & 0xFFFF;
        bb.getShort();                               // reserved
        bb.getInt();                                 // totalSfntSize
        bb.getShort();                               // majorVersion
        bb.getShort();                               // minorVersion
        bb.getInt();                                 // metaOffset
        bb.getInt();                                 // metaLength
        bb.getInt();                                 // metaOrigLength
        bb.getInt();                                 // privOffset
        bb.getInt();                                 // privLength

        List<Tbl> tables = new ArrayList<>(numTables);
        for (int i = 0; i < numTables; i++) {
            int tag = bb.getInt();
            int offset = bb.getInt();
            int compLength = bb.getInt();
            int origLength = bb.getInt();
            int checksum = bb.getInt();
            tables.add(new Tbl(tag, readTable(woff, offset, compLength, origLength), checksum));
        }
        // sfnt 要求表目录按 tag 升序排列
        tables.sort((a, b) -> Integer.compareUnsigned(a.tag, b.tag));

        int entrySelector = Integer.numberOfTrailingZeros(Integer.highestOneBit(numTables));
        int searchRange = (1 << entrySelector) * 16;
        int rangeShift = numTables * 16 - searchRange;

        int headerSize = 12 + numTables * 16;
        int cursor = headerSize;
        int[] dataOffsets = new int[numTables];
        for (int i = 0; i < numTables; i++) {
            dataOffsets[i] = cursor;
            cursor += tables.get(i).data.length;
            cursor = (cursor + 3) & ~3;
        }

        ByteBuffer out = ByteBuffer.allocate(cursor).order(ByteOrder.BIG_ENDIAN);
        out.putInt(flavor);
        out.putShort((short) numTables);
        out.putShort((short) searchRange);
        out.putShort((short) entrySelector);
        out.putShort((short) rangeShift);
        for (int i = 0; i < numTables; i++) {
            Tbl t = tables.get(i);
            out.putInt(t.tag);
            out.putInt(t.checksum);
            out.putInt(dataOffsets[i]);
            out.putInt(t.data.length);
        }
        int headDataOffset = -1;
        for (int i = 0; i < numTables; i++) {
            Tbl t = tables.get(i);
            byte[] data = t.data;
            if (t.tag == HEAD_TAG && data.length >= 12) {
                // 计算整字体校验和前，checkSumAdjustment 必须为 0
                data = data.clone();
                data[8] = 0;
                data[9] = 0;
                data[10] = 0;
                data[11] = 0;
                headDataOffset = dataOffsets[i];
            }
            out.put(data);
            int pad = (4 - (data.length & 3)) & 3;
            for (int p = 0; p < pad; p++) {
                out.put((byte) 0);
            }
        }
        byte[] bytes = out.array();
        if (headDataOffset >= 0) {
            int sum = checksum(bytes, 0, bytes.length);
            int adjustment = (FONT_MAGIC_CHECKSUM - sum) & 0xFFFFFFFF;
            int at = headDataOffset + 8;
            bytes[at] = (byte) (adjustment >>> 24);
            bytes[at + 1] = (byte) (adjustment >>> 16);
            bytes[at + 2] = (byte) (adjustment >>> 8);
            bytes[at + 3] = (byte) adjustment;
        }
        return bytes;
    }

    /** 读取单张表：未压缩时直接拷贝，压缩时 zlib 解压。 */
    private static byte[] readTable(byte[] woff, int offset, int compLength, int origLength)
            throws IOException {
        if (offset < 0 || compLength < 0 || offset + compLength > woff.length) {
            throw new IOException("WOFF 表数据越界");
        }
        if (compLength == origLength) {
            return Arrays.copyOfRange(woff, offset, offset + compLength);
        }
        Inflater inflater = new Inflater();
        try {
            inflater.setInput(woff, offset, compLength);
            byte[] out = new byte[origLength];
            int n = 0;
            while (n < origLength) {
                int read = inflater.inflate(out, n, origLength - n);
                if (read == 0 && (inflater.finished() || inflater.needsInput())) {
                    break;
                }
                n += read;
            }
            if (n != origLength) {
                throw new IOException("WOFF 表解压长度不符");
            }
            return out;
        } catch (DataFormatException e) {
            throw new IOException("WOFF 表解压失败", e);
        } finally {
            inflater.end();
        }
    }

    /** sfnt 校验和：按 4 字节大端累加。 */
    private static int checksum(byte[] data, int off, int len) {
        long sum = 0;
        for (int i = 0; i < len; i += 4) {
            long v = 0;
            for (int j = 0; j < 4; j++) {
                int idx = off + i + j;
                v = (v << 8) | ((idx < off + len && idx < data.length) ? (data[idx] & 0xFF) : 0);
            }
            sum = (sum + v) & 0xFFFFFFFFL;
        }
        return (int) sum;
    }

    /** sfnt 表记录。 */
    private static final class Tbl {
        final int tag;
        final byte[] data;
        final int checksum;

        Tbl(int tag, byte[] data, int checksum) {
            this.tag = tag;
            this.data = data;
            this.checksum = checksum;
        }
    }
}
