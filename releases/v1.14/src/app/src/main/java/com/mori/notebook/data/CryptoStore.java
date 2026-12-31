package com.mori.notebook.data;

import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;

import java.security.KeyStore;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/**
 * 本地存储透明加密。
 * <p>密钥由 AndroidKeyStore 生成并保管，不落盘、不可导出，用户不需要额外输入密码。
 * 文件布局：{@code MORI1 | ivLen(1) | iv | ciphertext+tag}。
 */
public final class CryptoStore {
    private static final String KS = "AndroidKeyStore";
    private static final String ALIAS = "mori_local_v1";
    private static final byte[] MAGIC = {'M', 'O', 'R', 'I', '1'};
    private static final int TAG_BITS = 128;
    private static final int IV_LEN = 12;

    private static volatile SecretKey cached;

    private CryptoStore() {
    }

    private static SecretKey key() throws Exception {
        SecretKey k = cached;
        if (k != null) return k;
        synchronized (CryptoStore.class) {
            if (cached != null) return cached;
            KeyStore ks = KeyStore.getInstance(KS);
            ks.load(null);
            if (ks.containsAlias(ALIAS)) {
                cached = (SecretKey) ks.getKey(ALIAS, null);
            } else {
                KeyGenerator kg = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KS);
                kg.init(new KeyGenParameterSpec.Builder(ALIAS,
                        KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                        .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                        .setKeySize(256)
                        .setRandomizedEncryptionRequired(true)
                        .build());
                cached = kg.generateKey();
            }
            return cached;
        }
    }

    /** 是否已加密（带 MORI1 头） */
    public static boolean isEncrypted(byte[] data) {
        if (data == null || data.length < MAGIC.length + 1 + IV_LEN + 16) return false;
        for (int i = 0; i < MAGIC.length; i++) {
            if (data[i] != MAGIC[i]) return false;
        }
        return true;
    }

    public static byte[] encrypt(byte[] plain) throws Exception {
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.ENCRYPT_MODE, key());
        byte[] iv = c.getIV();
        byte[] ct = c.doFinal(plain);
        byte[] out = new byte[MAGIC.length + 1 + iv.length + ct.length];
        System.arraycopy(MAGIC, 0, out, 0, MAGIC.length);
        out[MAGIC.length] = (byte) iv.length;
        System.arraycopy(iv, 0, out, MAGIC.length + 1, iv.length);
        System.arraycopy(ct, 0, out, MAGIC.length + 1 + iv.length, ct.length);
        return out;
    }

    public static byte[] decrypt(byte[] data) throws Exception {
        int ivLen = data[MAGIC.length] & 0xff;
        byte[] iv = new byte[ivLen];
        System.arraycopy(data, MAGIC.length + 1, iv, 0, ivLen);
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.DECRYPT_MODE, key(), new GCMParameterSpec(TAG_BITS, iv));
        return c.doFinal(data, MAGIC.length + 1 + ivLen, data.length - MAGIC.length - 1 - ivLen);
    }

    /** 流式加密文件（大文件不入内存） */
    public static void encryptFile(java.io.File src, java.io.File dst) throws Exception {
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.ENCRYPT_MODE, key());
        byte[] iv = c.getIV();
        try (java.io.OutputStream raw = new java.io.FileOutputStream(dst)) {
            raw.write(MAGIC);
            raw.write(iv.length);
            raw.write(iv);
            try (javax.crypto.CipherOutputStream out = new javax.crypto.CipherOutputStream(raw, c)) {
                copy(src, out);
            }
        }
    }

    /** 流式解密文件；src 无加密头时原样拷贝 */
    public static void decryptFile(java.io.File src, java.io.File dst) throws Exception {
        try (java.io.FileInputStream in = new java.io.FileInputStream(src)) {
            byte[] head = new byte[MAGIC.length + 1];
            int got = in.read(head);
            if (got < head.length || !isEncryptedHead(head)) {
                try (java.io.OutputStream out = new java.io.FileOutputStream(dst)) {
                    if (got > 0) out.write(head, 0, got);
                    byte[] buf = new byte[16384];
                    int n;
                    while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                }
                return;
            }
            byte[] iv = new byte[head[MAGIC.length] & 0xff];
            int r = 0;
            while (r < iv.length) {
                int n = in.read(iv, r, iv.length - r);
                if (n <= 0) throw new java.io.IOException("bad header");
                r += n;
            }
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.DECRYPT_MODE, key(), new GCMParameterSpec(TAG_BITS, iv));
            try (javax.crypto.CipherInputStream cin = new javax.crypto.CipherInputStream(in, c);
                 java.io.OutputStream out = new java.io.FileOutputStream(dst)) {
                byte[] buf = new byte[16384];
                int n;
                while ((n = cin.read(buf)) > 0) out.write(buf, 0, n);
            }
        }
    }

    private static boolean isEncryptedHead(byte[] head) {
        if (head.length < MAGIC.length + 1) return false;
        for (int i = 0; i < MAGIC.length; i++) {
            if (head[i] != MAGIC[i]) return false;
        }
        return true;
    }

    private static void copy(java.io.File src, java.io.OutputStream out) throws Exception {
        try (java.io.FileInputStream in = new java.io.FileInputStream(src)) {
            byte[] buf = new byte[16384];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        }
    }
}