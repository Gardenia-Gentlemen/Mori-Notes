package com.mori.notebook.data;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;

/**
 * 应用私有目录里 JSON 数据文件的读写。
 * <p>写入时自动 AES/GCM 加密（见 {@link CryptoStore}），读取时兼容 1.12 及更早的明文文件，
 * 下次保存即自动转成密文。
 */
public final class LocalStore {

    private LocalStore() {
    }

    /** 读取文本；文件不存在返回 null；无法解密时抛异常交给上层降级。 */
    public static String readText(File f) throws Exception {
        if (f == null || !f.exists()) return null;
        byte[] data = readAll(f);
        if (data.length == 0) return null;
        if (CryptoStore.isEncrypted(data)) {
            data = CryptoStore.decrypt(data);
        }
        return new String(data, StandardCharsets.UTF_8);
    }

    /** 原子写入（先写 .tmp 再改名），加密失败时退回明文，避免丢数据。 */
    public static void writeText(File f, String text) throws Exception {
        if (f == null) return;
        byte[] raw = text.getBytes(StandardCharsets.UTF_8);
        byte[] out;
        try {
            out = CryptoStore.encrypt(raw);
        } catch (Exception e) {
            out = raw;
        }
        File tmp = new File(f.getAbsolutePath() + ".tmp");
        try (FileOutputStream o = new FileOutputStream(tmp)) {
            o.write(out);
            o.getFD().sync();
        }
        if (!tmp.renameTo(f)) {
            // 某些设备 rename 失败时退化为直接覆盖
            try (FileOutputStream o = new FileOutputStream(f)) {
                o.write(out);
            }
            //noinspection ResultOfMethodCallIgnored
            tmp.delete();
        }
    }

    private static byte[] readAll(File f) throws Exception {
        try (FileInputStream in = new FileInputStream(f)) {
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int len;
            while ((len = in.read(buf)) > 0) bos.write(buf, 0, len);
            return bos.toByteArray();
        }
    }
}