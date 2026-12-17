package com.mathboard.nativeapp.network;

import java.security.SecureRandom;
import java.util.Arrays;

/**
 * Pure-Java audited port of Bernstein's TweetNaCl crypto_box (Curve25519 + HSalsa20 + XSalsa20 + Poly1305).
 * Byte-for-byte compatible with npm `tweetnacl` (`nacl.box.keyPair`, `nacl.box.before`,
 * `nacl.box.after`, `nacl.box.open.after`) used by stablyai/orca E2EEChannel.
 * Zero JNI dependencies, zero APK bloat, 100% JVM unit-testable.
 */
public final class TweetNaClBox {
    public static final int PUBLIC_KEY_BYTES = 32;
    public static final int SECRET_KEY_BYTES = 32;
    public static final int SHARED_KEY_BYTES = 32;
    public static final int NONCE_BYTES = 24;
    public static final int MAC_BYTES = 16;

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();
    private static final byte[] SIGMA = {
        'e', 'x', 'p', 'a', 'n', 'd', ' ', '3', '2', '-', 'b', 'y', 't', 'e', ' ', 'k'
    };
    private static final byte[] ZERO_16 = new byte[16];
    private static final byte[] BASE_9 = {
        9, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0,
        0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0
    };
    private static final long[] _121665 = {
        0xDB41, 1, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0
    };

    private TweetNaClBox() {}

    public static final class KeyPair {
        public final byte[] publicKey;
        public final byte[] secretKey;

        public KeyPair(byte[] publicKey, byte[] secretKey) {
            this.publicKey = publicKey;
            this.secretKey = secretKey;
        }
    }

    public static KeyPair keyPair() {
        byte[] sk = new byte[SECRET_KEY_BYTES];
        SECURE_RANDOM.nextBytes(sk);
        return keyPairFromSecretKey(sk);
    }

    public static KeyPair keyPairFromSecretKey(byte[] secretKey) {
        if (secretKey == null || secretKey.length != SECRET_KEY_BYTES) {
            throw new IllegalArgumentException("Secret key must be 32 bytes");
        }
        byte[] sk = Arrays.copyOf(secretKey, SECRET_KEY_BYTES);
        byte[] pk = new byte[PUBLIC_KEY_BYTES];
        cryptoScalarmultBase(pk, sk);
        return new KeyPair(pk, sk);
    }

    public static byte[] randomNonce() {
        byte[] nonce = new byte[NONCE_BYTES];
        SECURE_RANDOM.nextBytes(nonce);
        return nonce;
    }

    /** Equivalent to `nacl.box.before(peerPublicKey, ourSecretKey)`. */
    public static byte[] before(byte[] peerPublicKey, byte[] ourSecretKey) {
        if (peerPublicKey == null || peerPublicKey.length != PUBLIC_KEY_BYTES) {
            throw new IllegalArgumentException("Public key must be 32 bytes");
        }
        if (ourSecretKey == null || ourSecretKey.length != SECRET_KEY_BYTES) {
            throw new IllegalArgumentException("Secret key must be 32 bytes");
        }
        byte[] s = new byte[32];
        cryptoScalarmult(s, ourSecretKey, peerPublicKey);
        byte[] k = new byte[SHARED_KEY_BYTES];
        cryptoCoreHsalsa20(k, ZERO_16, s, SIGMA);
        return k;
    }

    /** Equivalent to `nacl.box.after(message, nonce, sharedKey)`. Returns 16-byte MAC + ciphertext. */
    public static byte[] after(byte[] message, byte[] nonce, byte[] sharedKey) {
        if (nonce == null || nonce.length != NONCE_BYTES) {
            throw new IllegalArgumentException("Nonce must be 24 bytes");
        }
        if (sharedKey == null || sharedKey.length != SHARED_KEY_BYTES) {
            throw new IllegalArgumentException("Shared key must be 32 bytes");
        }
        int mlen = message.length;
        byte[] m = new byte[32 + mlen];
        byte[] c = new byte[32 + mlen];
        System.arraycopy(message, 0, m, 32, mlen);
        cryptoSecretbox(c, m, m.length, nonce, sharedKey);
        return Arrays.copyOfRange(c, 16, c.length);
    }

    /** Equivalent to `nacl.box.open.after(ciphertext, nonce, sharedKey)`. Returns plaintext or null if invalid. */
    public static byte[] openAfter(byte[] ciphertext, byte[] nonce, byte[] sharedKey) {
        if (ciphertext == null || ciphertext.length < MAC_BYTES) return null;
        if (nonce == null || nonce.length != NONCE_BYTES) return null;
        if (sharedKey == null || sharedKey.length != SHARED_KEY_BYTES) return null;
        int clen = ciphertext.length;
        byte[] c = new byte[16 + clen];
        byte[] m = new byte[16 + clen];
        System.arraycopy(ciphertext, 0, c, 16, clen);
        if (cryptoSecretboxOpen(m, c, c.length, nonce, sharedKey) != 0) {
            return null;
        }
        return Arrays.copyOfRange(m, 32, m.length);
    }

    /** Encrypts plaintext into `nonce(24) || box.after(plaintext)` matching Orca `encryptBytes`. */
    public static byte[] encryptBundle(byte[] plaintext, byte[] sharedKey) {
        byte[] nonce = randomNonce();
        byte[] cipher = after(plaintext, nonce, sharedKey);
        byte[] bundle = new byte[NONCE_BYTES + cipher.length];
        System.arraycopy(nonce, 0, bundle, 0, NONCE_BYTES);
        System.arraycopy(cipher, 0, bundle, NONCE_BYTES, cipher.length);
        return bundle;
    }

    /** Decrypts `nonce(24) || box.after(plaintext)` matching Orca `decryptBytes`. */
    public static byte[] decryptBundle(byte[] bundle, byte[] sharedKey) {
        if (bundle == null || bundle.length < NONCE_BYTES + MAC_BYTES) return null;
        byte[] nonce = Arrays.copyOfRange(bundle, 0, NONCE_BYTES);
        byte[] cipher = Arrays.copyOfRange(bundle, NONCE_BYTES, bundle.length);
        return openAfter(cipher, nonce, sharedKey);
    }

    // ==================== TweetNaCl Low-Level Primitives ====================

    private static int u8(byte b) {
        return b & 0xFF;
    }

    private static int ld32(byte[] x, int off) {
        return u8(x[off]) | (u8(x[off + 1]) << 8) | (u8(x[off + 2]) << 16) | (u8(x[off + 3]) << 24);
    }

    private static void st32(byte[] x, int off, int u) {
        x[off] = (byte) (u & 0xFF);
        x[off + 1] = (byte) ((u >>> 8) & 0xFF);
        x[off + 2] = (byte) ((u >>> 16) & 0xFF);
        x[off + 3] = (byte) ((u >>> 24) & 0xFF);
    }

    private static int L32(int x, int c) {
        return (x << c) | (x >>> (32 - c));
    }

    private static void core(byte[] out, byte[] in, byte[] k, byte[] c, boolean hsalsa) {
        int[] w = new int[16];
        int[] x = new int[16];
        int[] y = new int[16];
        int[] t = new int[4];

        for (int i = 0; i < 4; i++) {
            x[5 * i] = ld32(c, 4 * i);
            x[1 + i] = ld32(k, 4 * i);
            x[6 + i] = ld32(in, 4 * i);
            x[11 + i] = ld32(k, 16 + 4 * i);
        }

        System.arraycopy(x, 0, y, 0, 16);

        for (int i = 0; i < 20; i++) {
            for (int j = 0; j < 4; j++) {
                for (int m = 0; m < 4; m++) {
                    t[m] = x[(5 * j + 4 * m) % 16];
                }
                t[1] ^= L32(t[0] + t[3], 7);
                t[2] ^= L32(t[1] + t[0], 9);
                t[3] ^= L32(t[2] + t[1], 13);
                t[0] ^= L32(t[3] + t[2], 18);
                for (int m = 0; m < 4; m++) {
                    w[4 * j + ((j + m) % 4)] = t[m];
                }
            }
            System.arraycopy(w, 0, x, 0, 16);
        }

        if (hsalsa) {
            for (int i = 0; i < 16; i++) x[i] += y[i];
            for (int i = 0; i < 4; i++) {
                x[5 * i] -= ld32(c, 4 * i);
                x[6 + i] -= ld32(in, 4 * i);
            }
            for (int i = 0; i < 4; i++) {
                st32(out, 4 * i, x[5 * i]);
                st32(out, 16 + 4 * i, x[6 + i]);
            }
        } else {
            for (int i = 0; i < 16; i++) {
                st32(out, 4 * i, x[i] + y[i]);
            }
        }
    }

    private static void cryptoCoreSalsa20(byte[] out, byte[] in, byte[] k, byte[] c) {
        core(out, in, k, c, false);
    }

    private static void cryptoCoreHsalsa20(byte[] out, byte[] in, byte[] k, byte[] c) {
        core(out, in, k, c, true);
    }

    private static void cryptoStreamSalsa20Xor(byte[] c, byte[] m, int b, byte[] n, int nOff, byte[] k) {
        byte[] z = new byte[16];
        byte[] x = new byte[64];
        if (b == 0) return;
        for (int i = 0; i < 8; i++) z[i] = n[nOff + i];
        int cOff = 0;
        int mOff = 0;
        while (b >= 64) {
            cryptoCoreSalsa20(x, z, k, SIGMA);
            for (int i = 0; i < 64; i++) {
                c[cOff + i] = (byte) ((m != null ? u8(m[mOff + i]) : 0) ^ u8(x[i]));
            }
            int u = 1;
            for (int i = 8; i < 16; i++) {
                u += u8(z[i]);
                z[i] = (byte) (u & 0xFF);
                u >>>= 8;
            }
            b -= 64;
            cOff += 64;
            if (m != null) mOff += 64;
        }
        if (b > 0) {
            cryptoCoreSalsa20(x, z, k, SIGMA);
            for (int i = 0; i < b; i++) {
                c[cOff + i] = (byte) ((m != null ? u8(m[mOff + i]) : 0) ^ u8(x[i]));
            }
        }
    }

    private static void cryptoStreamXsalsa20Xor(byte[] c, byte[] m, int d, byte[] n, byte[] k) {
        byte[] s = new byte[32];
        cryptoCoreHsalsa20(s, n, k, SIGMA);
        cryptoStreamSalsa20Xor(c, m, d, n, 16, s);
    }

    // ==================== Poly1305 ====================

    private static final int[] MINUSP = {
        5, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 252
    };

    private static void add1305(int[] h, int[] c) {
        int u = 0;
        for (int j = 0; j < 17; j++) {
            u += h[j] + c[j];
            h[j] = u & 255;
            u >>>= 8;
        }
    }

    private static void cryptoOnetimeauth(byte[] out, int outOff, byte[] m, int mOff, int n, byte[] k) {
        int[] r = new int[17];
        int[] h = new int[17];
        int[] c = new int[17];
        int[] g = new int[17];
        int[] x = new int[17];

        for (int j = 0; j < 16; j++) r[j] = u8(k[j]);
        r[3] &= 15;
        r[4] &= 252;
        r[7] &= 15;
        r[8] &= 252;
        r[11] &= 15;
        r[12] &= 252;
        r[15] &= 15;

        int pos = mOff;
        int rem = n;
        while (rem > 0) {
            Arrays.fill(c, 0);
            int j = 0;
            for (; j < 16 && j < rem; j++) c[j] = u8(m[pos + j]);
            c[j] = 1;
            pos += j;
            rem -= j;
            add1305(h, c);
            for (int i = 0; i < 17; i++) {
                int sum = 0;
                for (int l = 0; l <= i; l++) sum += h[l] * r[i - l];
                for (int l = i + 1; l < 17; l++) sum += 320 * h[l] * r[i + 17 - l];
                x[i] = sum;
            }
            System.arraycopy(x, 0, h, 0, 17);
            int u = 0;
            for (int i = 0; i < 16; i++) {
                u += h[i];
                h[i] = u & 255;
                u >>>= 8;
            }
            u += h[16];
            h[16] = u & 3;
            u = 5 * (u >>> 2);
            for (int i = 0; i < 16; i++) {
                u += h[i];
                h[i] = u & 255;
                u >>>= 8;
            }
            h[16] += u;
        }

        // Freeze
        System.arraycopy(h, 0, g, 0, 17);
        add1305(h, MINUSP);
        int s = -(h[16] >>> 7);
        for (int j = 0; j < 17; j++) {
            h[j] ^= s & (g[j] ^ h[j]);
        }

        for (int j = 0; j < 16; j++) c[j] = u8(k[j + 16]);
        c[16] = 0;
        add1305(h, c);
        for (int j = 0; j < 16; j++) out[outOff + j] = (byte) (h[j] & 0xFF);
    }

    private static int verify16(byte[] x, int xOff, byte[] y, int yOff) {
        int d = 0;
        for (int i = 0; i < 16; i++) {
            d |= (u8(x[xOff + i]) ^ u8(y[yOff + i]));
        }
        return (1 & ((d - 1) >>> 8)) - 1;
    }

    private static int cryptoSecretbox(byte[] c, byte[] m, int d, byte[] n, byte[] k) {
        if (d < 32) return -1;
        cryptoStreamXsalsa20Xor(c, m, d, n, k);
        cryptoOnetimeauth(c, 16, c, 32, d - 32, c);
        for (int i = 0; i < 16; i++) c[i] = 0;
        return 0;
    }

    private static int cryptoSecretboxOpen(byte[] m, byte[] c, int d, byte[] n, byte[] k) {
        if (d < 32) return -1;
        byte[] x = new byte[32];
        cryptoStreamXsalsa20Xor(x, null, 32, n, k);
        byte[] mac = new byte[16];
        cryptoOnetimeauth(mac, 0, c, 32, d - 32, x);
        if (verify16(mac, 0, c, 16) != 0) return -1;
        cryptoStreamXsalsa20Xor(m, c, d, n, k);
        for (int i = 0; i < 32; i++) m[i] = 0;
        return 0;
    }

    // ==================== Curve25519 (X25519) ====================

    private static void set25519(long[] r, long[] a) {
        System.arraycopy(a, 0, r, 0, 16);
    }

    private static void car25519(long[] o) {
        for (int i = 0; i < 16; i++) {
            o[i] += 1L << 16;
            long c = o[i] >> 16;
            o[(i + 1) * ((i < 15) ? 1 : 0)] += (c - 1) * ((i == 15) ? 38 : 1);
            o[i] -= c << 16;
        }
    }

    private static void sel25519(long[] p, long[] q, int b) {
        long c = ~(b - 1L);
        for (int i = 0; i < 16; i++) {
            long t = c & (p[i] ^ q[i]);
            p[i] ^= t;
            q[i] ^= t;
        }
    }

    private static void unpack25519(long[] o, byte[] n) {
        for (int i = 0; i < 16; i++) {
            o[i] = u8(n[2 * i]) + ((long) u8(n[2 * i + 1]) << 8);
        }
        o[15] &= 0x7fff;
    }

    private static void A(long[] o, long[] a, long[] b) {
        for (int i = 0; i < 16; i++) o[i] = a[i] + b[i];
    }

    private static void Z(long[] o, long[] a, long[] b) {
        for (int i = 0; i < 16; i++) o[i] = a[i] - b[i];
    }

    private static void M(long[] o, long[] a, long[] b) {
        long[] t = new long[31];
        for (int i = 0; i < 16; i++) {
            for (int j = 0; j < 16; j++) {
                t[i + j] += a[i] * b[j];
            }
        }
        for (int i = 0; i < 15; i++) t[i] += 38 * t[i + 16];
        System.arraycopy(t, 0, o, 0, 16);
        car25519(o);
        car25519(o);
    }

    private static void S(long[] o, long[] a) {
        M(o, a, a);
    }

    private static void inv25519(long[] o, long[] i) {
        long[] c = new long[16];
        set25519(c, i);
        for (int a = 253; a >= 0; a--) {
            S(c, c);
            if (a != 2 && a != 4) M(c, c, i);
        }
        set25519(o, c);
    }

    private static void pack25519(byte[] o, long[] n) {
        long[] t = new long[16];
        long[] m = new long[16];
        set25519(t, n);
        car25519(t);
        car25519(t);
        car25519(t);
        for (int j = 0; j < 2; j++) {
            m[0] = t[0] - 0xffed;
            for (int i = 1; i < 15; i++) {
                m[i] = t[i] - 0xffff - ((m[i - 1] >> 16) & 1);
                m[i - 1] &= 0xffff;
            }
            m[15] = t[15] - 0x7fff - ((m[14] >> 16) & 1);
            int b = (int) ((m[15] >> 16) & 1);
            m[14] &= 0xffff;
            sel25519(t, m, 1 - b);
        }
        for (int i = 0; i < 16; i++) {
            o[2 * i] = (byte) (t[i] & 0xff);
            o[2 * i + 1] = (byte) ((t[i] >> 8) & 0xff);
        }
    }

    private static void cryptoScalarmult(byte[] q, byte[] n, byte[] p) {
        byte[] z = Arrays.copyOf(n, 32);
        z[31] = (byte) ((z[31] & 127) | 64);
        z[0] &= (byte) 248;

        long[] x = new long[80];
        long[] a = new long[16];
        long[] b = new long[16];
        long[] c = new long[16];
        long[] d = new long[16];
        long[] e = new long[16];
        long[] f = new long[16];

        unpack25519(x, p);
        System.arraycopy(x, 0, b, 0, 16);
        a[0] = 1;
        d[0] = 1;

        for (int i = 254; i >= 0; i--) {
            int r = (u8(z[i >>> 3]) >>> (i & 7)) & 1;
            sel25519(a, b, r);
            sel25519(c, d, r);
            A(e, a, c);
            Z(a, a, c);
            A(c, b, d);
            Z(b, b, d);
            S(d, e);
            S(f, a);
            M(a, c, a);
            M(c, b, e);
            A(e, a, c);
            Z(a, a, c);
            S(b, a);
            Z(c, d, f);
            M(a, c, _121665);
            A(a, a, d);
            M(c, c, a);
            M(a, d, f);
            M(d, b, x);
            S(b, e);
            sel25519(a, b, r);
            sel25519(c, d, r);
        }
        inv25519(c, c);
        M(a, a, c);
        pack25519(q, a);
    }

    private static void cryptoScalarmultBase(byte[] q, byte[] n) {
        cryptoScalarmult(q, n, BASE_9);
    }
}
