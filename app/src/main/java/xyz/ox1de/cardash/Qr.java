package xyz.ox1de.cardash;

import java.nio.charset.StandardCharsets;

/**
 * A QR code for a short web link (29 x 29 squares) or a calendar entry (37 x 37, up to 106 characters), lowest error
 * correction, which a phone reads easily off a bright screen. Plain Java: tools/TripLogCheck.java checks it.
 */
final class Qr {

    static final int MAX = 106;

    /** @return [row][column], true = dark */
    static boolean[][] of(String text) {
        byte[] in = text.getBytes(StandardCharsets.UTF_8);
        if (in.length > MAX) throw new IllegalArgumentException("too long");
        boolean small = in.length <= 53;
        final int N = small ? 29 : 37, DATA = small ? 55 : 108, EC = small ? 15 : 26;
        // mode 0100 (bytes), 8 bits of length, the bytes, 0000, then filler
        byte[] cw = new byte[DATA + EC];
        int at = 0;
        at = put(cw, at, 4, 4);
        at = put(cw, at, in.length, 8);
        for (byte b : in) at = put(cw, at, b & 0xFF, 8);
        at += 4;
        for (int i = (at + 7) / 8, f = 0; i < DATA; i++, f++) cw[i] = (byte) (f % 2 == 0 ? 0xEC : 0x11);
        errorBytes(cw, DATA, EC);

        boolean[][] m = new boolean[N][N], fixed = new boolean[N][N];
        finder(m, fixed, 0, 0);
        finder(m, fixed, 0, N - 7);
        finder(m, fixed, N - 7, 0);
        for (int r = -2; r <= 2; r++) for (int c = -2; c <= 2; c++) set(m, fixed, N - 7 + r, N - 7 + c, Math.max(Math.abs(r), Math.abs(c)) != 1);
        for (int i = 8; i < N - 8; i++) { set(m, fixed, 6, i, i % 2 == 0); set(m, fixed, i, 6, i % 2 == 0); }
        format(m, fixed);

        // the data runs in two-wide columns, up and down from the bottom right
        int bit = 0;
        boolean up = true;
        for (int c = N - 1; c > 0; c -= 2, up = !up) {
            if (c == 6) c--;
            for (int i = 0; i < N; i++) {
                int r = up ? N - 1 - i : i;
                for (int x = c; x > c - 2; x--) {
                    if (fixed[r][x]) continue;
                    boolean on = bit < cw.length * 8 && (cw[bit / 8] >> (7 - bit % 8) & 1) == 1;
                    bit++;
                    m[r][x] = on ^ (r + x) % 2 == 0;               // mask 0, a chequerboard
                }
            }
        }
        return m;
    }

    private static int put(byte[] b, int at, int v, int bits) {
        for (int i = bits - 1; i >= 0; i--, at++) if ((v >> i & 1) == 1) b[at / 8] |= (byte) (0x80 >> at % 8);
        return at;
    }

    private static void set(boolean[][] m, boolean[][] fixed, int r, int c, boolean on) { m[r][c] = on; fixed[r][c] = true; }

    private static void finder(boolean[][] m, boolean[][] fixed, int r0, int c0) {
        final int N = m.length;
        for (int r = -1; r <= 7; r++) for (int c = -1; c <= 7; c++) {
            if (r0 + r < 0 || r0 + r >= N || c0 + c < 0 || c0 + c >= N) continue;
            int d = Math.max(Math.abs(r - 3), Math.abs(c - 3));
            set(m, fixed, r0 + r, c0 + c, d != 2 && d != 4);
        }
    }

    /** Says "lowest correction, mask 0", twice. */
    private static void format(boolean[][] m, boolean[][] fixed) {
        final int N = m.length;
        int data = 0b01000, rem = data;
        for (int i = 0; i < 10; i++) rem = rem << 1 ^ (rem >> 9) * 0x537;
        int f = (data << 10 | rem) ^ 0x5412;
        for (int i = 0; i < 15; i++) {
            boolean on = (f >> i & 1) == 1;
            if (i < 6) set(m, fixed, i, 8, on);
            else if (i < 8) set(m, fixed, i + 1, 8, on);
            else if (i == 8) set(m, fixed, 8, 7, on);
            else set(m, fixed, 8, 14 - i, on);
            if (i < 8) set(m, fixed, 8, N - 1 - i, on);
            else set(m, fixed, N - 15 + i, 8, on);
        }
        set(m, fixed, N - 8, 8, true);
    }

    private static int mul(int x, int y) {
        int z = 0;
        for (int i = 7; i >= 0; i--) { z = z << 1 ^ (z >> 7) * 0x11D; z ^= (y >> i & 1) * x; }
        return z & 0xFF;
    }

    /** Reed-Solomon: the last bytes let a phone repair a few misread squares. */
    private static void errorBytes(byte[] cw, int DATA, int EC) {
        int[] gen = new int[EC];
        gen[EC - 1] = 1;
        for (int i = 0, root = 1; i < EC; i++, root = mul(root, 2))
            for (int j = 0; j < EC; j++) { gen[j] = mul(gen[j], root); if (j + 1 < EC) gen[j] ^= gen[j + 1]; }
        int[] rem = new int[EC];
        for (int i = 0; i < DATA; i++) {
            int f = (cw[i] & 0xFF) ^ rem[0];
            System.arraycopy(rem, 1, rem, 0, EC - 1);
            rem[EC - 1] = 0;
            for (int j = 0; j < EC; j++) rem[j] ^= mul(gen[j], f);
        }
        for (int j = 0; j < EC; j++) cw[DATA + j] = (byte) rem[j];
    }
}
