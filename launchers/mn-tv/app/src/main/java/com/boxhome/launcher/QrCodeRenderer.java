package com.boxhome.launcher;

import android.graphics.Bitmap;
import android.graphics.Color;

import java.nio.charset.StandardCharsets;

/**
 * Self-contained, zero-dependency ISO/IEC 18004 QR Code encoder & bitmap renderer
 * (Versions 1-6, Byte mode, Error Correction Level M with V6-L fallback, up to 134 bytes).
 * Produces crisp high-contrast scannable QR bitmaps with a 4-module quiet zone for Smart TV pairing.
 */
final class QrCodeRenderer {

    private static final int[] V_TOTAL_DATA_M = {0, 16, 28, 44, 64, 86, 108};
    private static final int[] V_BLOCKS_M = {0, 1, 1, 1, 2, 2, 4};
    private static final int[] V_ECC_PER_BLOCK_M = {0, 10, 16, 26, 18, 24, 16};
    private static final int[] V_MAX_BYTES_M = {0, 14, 26, 42, 62, 84, 106};

    static Bitmap renderBitmap(String text, int targetPx) {
        if (text == null || text.isEmpty()) return null;
        try {
            boolean[][] modules = encode(text.getBytes(StandardCharsets.UTF_8));
            if (modules == null) return null;
            int n = modules.length;
            int quiet = 4;
            int totalModules = n + quiet * 2;
            int scale = Math.max(4, targetPx / totalModules);
            int imgSize = totalModules * scale;

            int[] pixels = new int[imgSize * imgSize];
            java.util.Arrays.fill(pixels, Color.WHITE);
            for (int y = 0; y < n; y++) {
                int py0 = (y + quiet) * scale;
                for (int x = 0; x < n; x++) {
                    if (!modules[y][x]) continue;
                    int px0 = (x + quiet) * scale;
                    for (int dy = 0; dy < scale; dy++) {
                        int rowStart = (py0 + dy) * imgSize + px0;
                        for (int dx = 0; dx < scale; dx++) {
                            pixels[rowStart + dx] = 0xFF0A0F1A;
                        }
                    }
                }
            }
            Bitmap bmp = Bitmap.createBitmap(imgSize, imgSize, Bitmap.Config.ARGB_8888);
            bmp.setPixels(pixels, 0, imgSize, 0, 0, imgSize, imgSize);
            return bmp;
        } catch (Throwable t) {
            return null;
        }
    }

    static boolean[][] encode(byte[] payload) {
        int ver = -1;
        int ecFormatBits = 0; // M = 00
        int totalDataBytes = 0;
        int numBlocks = 0;
        int eccPerBlock = 0;

        for (int v = 1; v <= 6; v++) {
            if (payload.length <= V_MAX_BYTES_M[v]) {
                ver = v;
                ecFormatBits = 0; // M
                totalDataBytes = V_TOTAL_DATA_M[v];
                numBlocks = V_BLOCKS_M[v];
                eccPerBlock = V_ECC_PER_BLOCK_M[v];
                break;
            }
        }
        if (ver < 0 && payload.length <= 134) {
            // Fallback to Version 6, Error Correction Level L (01): 2 blocks x (68 data, 18 ecc)
            ver = 6;
            ecFormatBits = 1; // L
            totalDataBytes = 136;
            numBlocks = 2;
            eccPerBlock = 18;
        }
        if (ver < 0) return null;

        // 1. Build bit stream: Byte Mode (0100) + 8-bit length + UTF-8 bytes + terminator + pad bytes
        BitBuffer bb = new BitBuffer(totalDataBytes * 8);
        bb.append(0b0100, 4);
        bb.append(payload.length, 8);
        for (byte b : payload) bb.append(b & 0xFF, 8);
        int remBits = totalDataBytes * 8 - bb.bitLength;
        bb.append(0, Math.min(4, remBits));
        while (bb.bitLength % 8 != 0) bb.append(0, 1);
        int padToggle = 0;
        while (bb.bitLength < totalDataBytes * 8) {
            bb.append((padToggle++ % 2 == 0) ? 0xEC : 0x11, 8);
        }
        byte[] dataBytes = bb.toByteArray();

        // 2. Compute Reed-Solomon ECC per block and interleave codewords
        int dataPerBlock = totalDataBytes / numBlocks;
        byte[][] dataBlocks = new byte[numBlocks][dataPerBlock];
        byte[][] eccBlocks = new byte[numBlocks][eccPerBlock];
        byte[] rsGen = rsGeneratorPoly(eccPerBlock);
        for (int b = 0; b < numBlocks; b++) {
            System.arraycopy(dataBytes, b * dataPerBlock, dataBlocks[b], 0, dataPerBlock);
            eccBlocks[b] = rsComputeRemainder(dataBlocks[b], rsGen);
        }

        byte[] allCodewords = new byte[totalDataBytes + numBlocks * eccPerBlock];
        int cwIdx = 0;
        for (int i = 0; i < dataPerBlock; i++) {
            for (int b = 0; b < numBlocks; b++) allCodewords[cwIdx++] = dataBlocks[b][i];
        }
        for (int i = 0; i < eccPerBlock; i++) {
            for (int b = 0; b < numBlocks; b++) allCodewords[cwIdx++] = eccBlocks[b][i];
        }

        // 3. Draw function patterns on version matrix
        int size = ver * 4 + 17;
        boolean[][] base = new boolean[size][size];
        boolean[][] isFunc = new boolean[size][size];
        drawFunctionPatterns(base, isFunc, ver, size);
        placeCodewords(base, isFunc, size, allCodewords);

        // 4. Evaluate masks 0..7 and select lowest penalty
        int bestMask = 0;
        int bestPenalty = Integer.MAX_VALUE;
        boolean[][] bestMatrix = null;
        for (int mask = 0; mask < 8; mask++) {
            boolean[][] cand = applyMask(base, isFunc, size, mask);
            drawFormatBits(cand, size, ecFormatBits, mask);
            int pen = computePenalty(cand, size);
            if (pen < bestPenalty) {
                bestPenalty = pen;
                bestMask = mask;
                bestMatrix = cand;
            }
        }
        return bestMatrix;
    }

    private static void drawFunctionPatterns(boolean[][] m, boolean[][] f, int ver, int size) {
        // Timing patterns
        for (int i = 0; i < size; i++) {
            setFunc(m, f, 6, i, i % 2 == 0);
            setFunc(m, f, i, 6, i % 2 == 0);
        }
        // 3 Finder patterns + 1-module separators
        drawFinder(m, f, size, 3, 3);
        drawFinder(m, f, size, size - 4, 3);
        drawFinder(m, f, size, 3, size - 4);

        // Single Alignment pattern for V2..V6 at (size - 7, size - 7)
        if (ver >= 2) {
            int c = size - 7;
            for (int dy = -2; dy <= 2; dy++) {
                for (int dx = -2; dx <= 2; dx++) {
                    int dist = Math.max(Math.abs(dx), Math.abs(dy));
                    setFunc(m, f, c + dx, c + dy, dist != 1);
                }
            }
        }
        // Reserve format info areas + fixed dark module
        for (int i = 0; i <= 5; i++) {
            setFunc(m, f, 8, i, false);
            setFunc(m, f, i, 8, false);
        }
        setFunc(m, f, 8, 7, false);
        setFunc(m, f, 8, 8, false);
        setFunc(m, f, 7, 8, false);
        for (int i = size - 8; i < size; i++) setFunc(m, f, i, 8, false);
        for (int i = size - 7; i < size; i++) setFunc(m, f, 8, i, false);
        setFunc(m, f, 8, size - 8, true); // Fixed dark module
    }

    private static void drawFinder(boolean[][] m, boolean[][] f, int size, int cx, int cy) {
        for (int dy = -4; dy <= 4; dy++) {
            for (int dx = -4; dx <= 4; dx++) {
                int x = cx + dx;
                int y = cy + dy;
                if (x < 0 || x >= size || y < 0 || y >= size) continue;
                int dist = Math.max(Math.abs(dx), Math.abs(dy));
                boolean dark = (dist != 2 && dist != 4);
                setFunc(m, f, x, y, dark);
            }
        }
    }

    private static void setFunc(boolean[][] m, boolean[][] f, int x, int y, boolean dark) {
        m[y][x] = dark;
        f[y][x] = true;
    }

    private static void placeCodewords(boolean[][] m, boolean[][] f, int size, byte[] data) {
        int bitIdx = 0;
        int totalBits = data.length * 8;
        boolean upward = true;
        for (int right = size - 1; right >= 1; right -= 2) {
            if (right == 6) right = 5;
            for (int vert = 0; vert < size; vert++) {
                int y = upward ? (size - 1 - vert) : vert;
                for (int j = 0; j < 2; j++) {
                    int x = right - j;
                    if (!f[y][x]) {
                        boolean dark = false;
                        if (bitIdx < totalBits) {
                            dark = (((data[bitIdx >>> 3] >>> (7 - (bitIdx & 7))) & 1) != 0);
                            bitIdx++;
                        }
                        m[y][x] = dark;
                    }
                }
            }
            upward = !upward;
        }
    }

    private static boolean[][] applyMask(boolean[][] base, boolean[][] f, int size, int mask) {
        boolean[][] out = new boolean[size][size];
        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                boolean invert = false;
                if (!f[y][x]) {
                    switch (mask) {
                        case 0: invert = ((x + y) % 2 == 0); break;
                        case 1: invert = (y % 2 == 0); break;
                        case 2: invert = (x % 3 == 0); break;
                        case 3: invert = ((x + y) % 3 == 0); break;
                        case 4: invert = ((x / 3 + y / 2) % 2 == 0); break;
                        case 5: invert = ((x * y) % 2 + (x * y) % 3 == 0); break;
                        case 6: invert = (((x * y) % 2 + (x * y) % 3) % 2 == 0); break;
                        case 7: invert = (((x + y) % 2 + (x * y) % 3) % 2 == 0); break;
                    }
                }
                out[y][x] = base[y][x] ^ invert;
            }
        }
        return out;
    }

    private static void drawFormatBits(boolean[][] m, int size, int ecFormatBits, int mask) {
        int data = (ecFormatBits << 3) | mask;
        int rem = data;
        for (int i = 0; i < 10; i++) {
            rem = (rem << 1) ^ (((rem >>> 9) & 1) * 0x537);
        }
        int bits = ((data << 10) | rem) ^ 0x5412;

        // Copy 1 (top-left): bit 14 at (0,8) .. bit 0 at (8,0)
        for (int i = 0; i <= 5; i++) m[8][i] = (((bits >>> (14 - i)) & 1) != 0);
        m[8][7] = (((bits >>> 8) & 1) != 0);
        m[8][8] = (((bits >>> 7) & 1) != 0);
        m[7][8] = (((bits >>> 6) & 1) != 0);
        for (int i = 0; i <= 5; i++) m[5 - i][8] = (((bits >>> (5 - i)) & 1) != 0);

        // Copy 2 (bottom-left vertical + top-right horizontal)
        for (int i = 0; i <= 6; i++) m[size - 1 - i][8] = (((bits >>> (14 - i)) & 1) != 0);
        for (int i = 0; i <= 7; i++) m[8][size - 8 + i] = (((bits >>> (7 - i)) & 1) != 0);
        m[size - 8][8] = true;
    }

    private static int computePenalty(boolean[][] m, int size) {
        int pen = 0;
        // Horizontal & vertical runs of >= 5
        for (int y = 0; y < size; y++) {
            int runLen = 1;
            for (int x = 1; x < size; x++) {
                if (m[y][x] == m[y][x - 1]) runLen++;
                else {
                    if (runLen >= 5) pen += 3 + (runLen - 5);
                    runLen = 1;
                }
            }
            if (runLen >= 5) pen += 3 + (runLen - 5);
        }
        for (int x = 0; x < size; x++) {
            int runLen = 1;
            for (int y = 1; y < size; y++) {
                if (m[y][x] == m[y - 1][x]) runLen++;
                else {
                    if (runLen >= 5) pen += 3 + (runLen - 5);
                    runLen = 1;
                }
            }
            if (runLen >= 5) pen += 3 + (runLen - 5);
        }
        // 2x2 blocks of same color
        for (int y = 0; y < size - 1; y++) {
            for (int x = 0; x < size - 1; x++) {
                boolean c = m[y][x];
                if (c == m[y][x + 1] && c == m[y + 1][x] && c == m[y + 1][x + 1]) pen += 3;
            }
        }
        // Balance of dark modules
        int dark = 0;
        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) if (m[y][x]) dark++;
        }
        int total = size * size;
        int k = Math.abs(dark * 20 - total * 10) / total;
        pen += k * 10;
        return pen;
    }

    private static byte[] rsGeneratorPoly(int degree) {
        byte[] poly = new byte[degree];
        poly[degree - 1] = 1;
        int root = 1;
        for (int i = 0; i < degree; i++) {
            for (int j = 0; j < degree; j++) {
                poly[j] = (byte) gfMul(poly[j] & 0xFF, root);
                if (j + 1 < degree) poly[j] ^= poly[j + 1];
            }
            root = gfMul(root, 0x02);
        }
        return poly;
    }

    private static byte[] rsComputeRemainder(byte[] data, byte[] gen) {
        int deg = gen.length;
        byte[] rem = new byte[deg];
        for (byte b : data) {
            int factor = (b ^ rem[0]) & 0xFF;
            System.arraycopy(rem, 1, rem, 0, deg - 1);
            rem[deg - 1] = 0;
            for (int i = 0; i < deg; i++) {
                rem[i] ^= (byte) gfMul(gen[i] & 0xFF, factor);
            }
        }
        return rem;
    }

    private static int gfMul(int x, int y) {
        int z = 0;
        for (int i = 7; i >= 0; i--) {
            z = (z << 1) ^ ((z >>> 7) * 0x11D);
            z ^= ((y >>> i) & 1) * x;
        }
        return z;
    }

    private static final class BitBuffer {
        private final byte[] buf;
        int bitLength = 0;

        BitBuffer(int maxBits) {
            this.buf = new byte[(maxBits + 7) / 8];
        }

        void append(int val, int len) {
            for (int i = len - 1; i >= 0; i--) {
                if (((val >>> i) & 1) != 0) {
                    buf[bitLength >>> 3] |= (byte) (1 << (7 - (bitLength & 7)));
                }
                bitLength++;
            }
        }

        byte[] toByteArray() {
            return buf;
        }
    }
}
