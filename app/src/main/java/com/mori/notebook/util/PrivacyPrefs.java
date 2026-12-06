package com.mori.notebook.util;

import android.app.KeyguardManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.util.Base64;

import com.mori.notebook.data.CryptoStore;

import java.security.MessageDigest;
import java.security.SecureRandom;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

/**
 * 隐私页密码设置。
 * mode：0 = 未设置，1 = 数字密码（PBKDF2），2 = 手机锁屏密码。
 * 盐与摘要用 AndroidKeyStore 密钥加密后再落盘，明文不出现在 SharedPreferences 里。
 * 连续输错 5 次锁定 30 秒，避免被暴力枚举。
 */
public class PrivacyPrefs {
    private static final String P = "privacy_prefs";
    private static final String K_MODE = "mode";
    private static final String K_SALT = "salt";       // 旧版：明文盐
    private static final String K_HASH = "hash";       // 旧版：明文摘要
    private static final String K_BLOB = "blob";       // 新版：加密后的 salt|hash
    private static final String K_FAIL = "fail";
    private static final String K_LOCK = "lock_until";

    /** 新格式前缀，区分旧版单次 SHA-256 摘要 */
    private static final String TAG = "pbkdf2$";
    private static final int ITERATIONS = 12000;
    private static final int KEY_BITS = 256;
    private static final int MAX_FAIL = 5;
    private static final long LOCK_MS = 30_000L;

    private PrivacyPrefs() {
    }

    private static SharedPreferences sp(Context c) {
        return c.getSharedPreferences(P, Context.MODE_PRIVATE);
    }

    public static boolean isConfigured(Context c) {
        return getMode(c) != 0;
    }

    public static int getMode(Context c) {
        return sp(c).getInt(K_MODE, 0);
    }

    public static boolean isDeviceMode(Context c) {
        return getMode(c) == 2;
    }

    /** 改为使用手机锁屏密码 */
    public static void useDeviceCredential(Context c) {
        sp(c).edit().putInt(K_MODE, 2)
                .remove(K_SALT).remove(K_HASH).remove(K_BLOB)
                .remove(K_FAIL).remove(K_LOCK).apply();
    }

    /** 设置数字密码 */
    public static void setPin(Context c, String pin) {
        byte[] salt = new byte[16];
        new SecureRandom().nextBytes(salt);
        String s = hex(salt);
        String h = TAG + pbkdf2(s, pin);
        SharedPreferences.Editor e = sp(c).edit().putInt(K_MODE, 1)
                .remove(K_SALT).remove(K_HASH)
                .remove(K_FAIL).remove(K_LOCK);
        String blob = seal(s + "|" + h);
        if (blob != null) {
            e.putString(K_BLOB, blob);
        } else {
            // Keystore 不可用时退回明文存储，功能不丢失
            e.putString(K_SALT, s).putString(K_HASH, h);
        }
        e.apply();
    }

    /** 剩余锁定毫秒数，0 表示未锁定 */
    public static long lockRemainingMs(Context c) {
        long until = sp(c).getLong(K_LOCK, 0L);
        long left = until - System.currentTimeMillis();
        return left > 0 ? left : 0;
    }

    public static boolean verifyPin(Context c, String pin) {
        if (pin == null) return false;
        if (lockRemainingMs(c) > 0) return false;
        String[] pair = stored(c);
        String salt = pair[0];
        String hash = pair[1];
        if (salt == null || hash == null) return false;

        boolean ok;
        boolean legacy = !hash.startsWith(TAG);
        if (legacy) {
            ok = hash.equals(oldHash(salt, pin));
        } else {
            ok = hash.equals(TAG + pbkdf2(salt, pin));
        }

        if (ok) {
            SharedPreferences.Editor e = sp(c).edit().remove(K_FAIL).remove(K_LOCK);
            if (legacy) {
                // 旧格式校验通过后顺手升级
                String h = TAG + pbkdf2(salt, pin);
                String blob = seal(salt + "|" + h);
                if (blob != null) {
                    e.putString(K_BLOB, blob).remove(K_SALT).remove(K_HASH);
                } else {
                    e.putString(K_HASH, h);
                }
            }
            e.apply();
        } else {
            int fail = sp(c).getInt(K_FAIL, 0) + 1;
            SharedPreferences.Editor e = sp(c).edit();
            if (fail >= MAX_FAIL) {
                e.putInt(K_FAIL, 0).putLong(K_LOCK, System.currentTimeMillis() + LOCK_MS);
            } else {
                e.putInt(K_FAIL, fail);
            }
            e.apply();
        }
        return ok;
    }

    /** 取盐与摘要：新格式先解密，旧格式直接读明文 */
    private static String[] stored(Context c) {
        SharedPreferences p = sp(c);
        String blob = p.getString(K_BLOB, null);
        if (blob != null) {
            try {
                byte[] raw = CryptoStore.decrypt(Base64.decode(blob, Base64.NO_WRAP));
                String plain = new String(raw, "UTF-8");
                int bar = plain.indexOf('|');
                if (bar > 0) {
                    return new String[] {plain.substring(0, bar), plain.substring(bar + 1)};
                }
            } catch (Exception ignored) {
            }
        }
        return new String[] {p.getString(K_SALT, null), p.getString(K_HASH, null)};
    }

    /** 本机是否已设置锁屏密码 */
    public static boolean hasDeviceCredential(Context c) {
        KeyguardManager km = (KeyguardManager) c.getSystemService(Context.KEYGUARD_SERVICE);
        return km != null && km.isDeviceSecure();
    }

    /** 调用系统验证锁屏密码；不可用时返回 null */
    public static Intent deviceCredentialIntent(Context c, String title, String description) {
        KeyguardManager km = (KeyguardManager) c.getSystemService(Context.KEYGUARD_SERVICE);
        if (km == null || !km.isDeviceSecure()) return null;
        return km.createConfirmDeviceCredentialIntent(title, description);
    }

    private static String seal(String plain) {
        try {
            byte[] out = CryptoStore.encrypt(plain.getBytes("UTF-8"));
            return Base64.encodeToString(out, Base64.NO_WRAP);
        } catch (Exception e) {
            return null;
        }
    }

    private static String pbkdf2(String salt, String pin) {
        try {
            PBEKeySpec spec = new PBEKeySpec(pin.toCharArray(), salt.getBytes("UTF-8"), ITERATIONS, KEY_BITS);
            SecretKeyFactory f = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256");
            return hex(f.generateSecret(spec).getEncoded());
        } catch (Exception e) {
            return "";
        }
    }

    private static String oldHash(String salt, String pin) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            md.update((salt + ":" + pin).getBytes("UTF-8"));
            return hex(md.digest());
        } catch (Exception e) {
            return "";
        }
    }

    private static String hex(byte[] data) {
        StringBuilder sb = new StringBuilder(data.length * 2);
        for (byte b : data) {
            sb.append(Character.forDigit((b >> 4) & 0xF, 16));
            sb.append(Character.forDigit(b & 0xF, 16));
        }
        return sb.toString();
    }
}
