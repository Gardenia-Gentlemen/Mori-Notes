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

    private CryptoStore() {
    }

    private static SecretKey key() throws Exception {
        KeyStore ks = KeyStore.getInstance(KS);
        ks.load(null);
        if (ks.containsAlias(ALIAS)) {
            return (SecretKey) ks.getKey(ALIAS, null);
        }
        KeyGenerator kg = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KS);
        kg.init(new KeyGenParameterSpec.Builder(ALIAS,
                KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .setRandomizedEncryptionRequired(true)
                .build());
        return kg.generateKey();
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
}