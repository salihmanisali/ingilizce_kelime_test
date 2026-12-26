package com.kelime.service;

import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/**
 * Self-contained ISO/IEC 18004 QR Code (Byte mode, Error Correction Level M, Versions 1-6)
 * SVG generator with zero external dependencies.
 */
@Service
public class QrCodeService {

    // Version 1..6 parameters for EC Level M: {size, totalDataCodewords, ecPerBlock, numBlocks, alignCenter}
    private static final int[][] VERSION_M = {
            null,
            {21, 16, 10, 1, 0},   // v1 (max 14 bytes)
            {25, 28, 16, 1, 18},  // v2 (max 26 bytes)
            {29, 44, 26, 1, 22},  // v3 (max 42 bytes)
            {33, 64, 18, 2, 26},  // v4 (max 62 bytes)
            {37, 86, 24, 2, 30},  // v5 (max 84 bytes)
            {41, 108, 16, 4, 34}  // v6 (max 106 bytes)
    };

    // Format info bits for EC Level M (00) + mask 0..7 (precomputed BCH(15,5) XOR 101010000010010)
    private static final int[] FORMAT_INFO_M = {
            0x5412, 0x5125, 0x5E7C, 0x5B4B, 0x45F9, 0x40CE, 0x4F97, 0x4AA0
    };

    private static final int[] GF_EXP = new int[512];
    private static final int[] GF_LOG = new int[256];

    static {
        int x = 1;
        for (int i = 0; i < 255; i++) {
            GF_EXP[i] = x;
            GF_LOG[x] = i;
            x <<= 1;
            if ((x & 0x100) != 0) {
                x ^= 0x11D;
            }
        }
        for (int i = 255; i < 512; i++) {
            GF_EXP[i] = GF_EXP[i - 255];
        }
    }

    public String generateSvg(String text) {
        boolean[][] modules = encode(text);
        int size = modules.length;
        int quiet = 4;
        int viewSize = size + quiet * 2;

        StringBuilder sb = new StringBuilder();
        sb.append("<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 ")
                .append(viewSize).append(" ").append(viewSize)
                .append("\" shape-rendering=\"crispEdges\">");
        sb.append("<rect width=\"100%\" height=\"100%\" fill=\"#ffffff\"/>");
        sb.append("<path fill=\"#111827\" d=\"");
        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                if (modules[y][x]) {
                    sb.append("M").append(x + quiet).append(",").append(y + quiet).append("h1v1h-1z");
                }
            }
        }
        sb.append("\"/></svg>");
        return sb.toString();
    }

    public boolean[][] encode(String text) {
        byte[] data = text.getBytes(StandardCharsets.UTF_8);
        int version = selectVersion(data.length);
        int[] params = VERSION_M[version];
        int size = params[0];
        int totalDataCw = params[1];
        int ecPerBlock = params[2];
        int numBlocks = params[3];
        int alignCenter = params[4];

        // 1. Build data codewords (Byte mode 0100 + 8-bit length + bytes + terminator + pad)
        byte[] dataCw = buildDataCodewords(data, totalDataCw);

        // 2. Split into blocks, compute Reed-Solomon EC, and interleave
        byte[] finalCodewords = interleaveWithEc(dataCw, numBlocks, ecPerBlock);

        // 3. Draw function patterns
        boolean[][] isFunction = new boolean[size][size];
        boolean[][] baseModules = new boolean[size][size];
        drawFunctionPatterns(baseModules, isFunction, size, alignCenter);

        // 4. Place data bits
        placeDataBits(baseModules, isFunction, finalCodewords);

        // 5. Try masks 0..7 and pick lowest penalty
        int bestMask = 0;
        int bestPenalty = Integer.MAX_VALUE;
        boolean[][] bestMatrix = null;

        for (int mask = 0; mask < 8; mask++) {
            boolean[][] candidate = copyMatrix(baseModules);
            applyMask(candidate, isFunction, mask);
            drawFormatBits(candidate, FORMAT_INFO_M[mask]);
            int penalty = computePenalty(candidate);
            if (penalty < bestPenalty) {
                bestPenalty = penalty;
                bestMask = mask;
                bestMatrix = candidate;
            }
        }

        return bestMatrix;
    }

    private int selectVersion(int byteLen) {
        for (int v = 1; v < VERSION_M.length; v++) {
            // Byte mode overhead: 4 bits mode + 8 bits length + 4 bits terminator = 2 bytes
            if (byteLen + 2 <= VERSION_M[v][1]) {
                return v;
            }
        }
        throw new IllegalArgumentException("QR kodu için metin çok uzun: " + byteLen + " bayt");
    }

    private byte[] buildDataCodewords(byte[] data, int totalDataCw) {
        int totalBits = totalDataCw * 8;
        boolean[] bits = new boolean[totalBits];
        int pos = 0;

        // Mode indicator: Byte mode = 0100
        pos = appendBits(bits, pos, 0b0100, 4);
        // Character count indicator (8 bits for versions 1-9)
        pos = appendBits(bits, pos, data.length, 8);
        // Data bytes
        for (byte b : data) {
            pos = appendBits(bits, pos, b & 0xFF, 8);
        }
        // Terminator (up to 4 zero bits)
        int termLen = Math.min(4, totalBits - pos);
        pos += termLen;
        // Pad to byte boundary
        while (pos % 8 != 0) {
            pos++;
        }

        byte[] cw = new byte[totalDataCw];
        int bytePos = 0;
        for (int i = 0; i < pos; i += 8) {
            int val = 0;
            for (int j = 0; j < 8; j++) {
                val = (val << 1) | (bits[i + j] ? 1 : 0);
            }
            cw[bytePos++] = (byte) val;
        }
        // Pad codewords alternating 0xEC, 0x11
        int padIdx = 0;
        while (bytePos < totalDataCw) {
            cw[bytePos++] = (byte) ((padIdx++ % 2 == 0) ? 0xEC : 0x11);
        }
        return cw;
    }

    private int appendBits(boolean[] bits, int pos, int val, int count) {
        for (int i = count - 1; i >= 0; i--) {
            bits[pos++] = ((val >>> i) & 1) != 0;
        }
        return pos;
    }

    private byte[] interleaveWithEc(byte[] dataCw, int numBlocks, int ecPerBlock) {
        int dataPerBlock = dataCw.length / numBlocks;
        byte[][] dataBlocks = new byte[numBlocks][dataPerBlock];
        byte[][] ecBlocks = new byte[numBlocks][ecPerBlock];

        int[] generator = rsGeneratorPoly(ecPerBlock);

        for (int b = 0; b < numBlocks; b++) {
            System.arraycopy(dataCw, b * dataPerBlock, dataBlocks[b], 0, dataPerBlock);
            ecBlocks[b] = rsComputeRemainder(dataBlocks[b], generator, ecPerBlock);
        }

        byte[] result = new byte[dataCw.length + numBlocks * ecPerBlock];
        int idx = 0;
        for (int i = 0; i < dataPerBlock; i++) {
            for (int b = 0; b < numBlocks; b++) {
                result[idx++] = dataBlocks[b][i];
            }
        }
        for (int i = 0; i < ecPerBlock; i++) {
            for (int b = 0; b < numBlocks; b++) {
                result[idx++] = ecBlocks[b][i];
            }
        }
        return result;
    }

    private int[] rsGeneratorPoly(int degree) {
        int[] poly = {1};
        for (int i = 0; i < degree; i++) {
            int[] next = new int[poly.length + 1];
            int factor = GF_EXP[i];
            for (int j = 0; j < poly.length; j++) {
                next[j] ^= poly[j];
                next[j + 1] ^= gfMul(poly[j], factor);
            }
            poly = next;
        }
        return poly;
    }

    private byte[] rsComputeRemainder(byte[] data, int[] generator, int ecLen) {
        int[] rem = new int[ecLen];
        for (byte b : data) {
            int factor = (b & 0xFF) ^ rem[0];
            System.arraycopy(rem, 1, rem, 0, ecLen - 1);
            rem[ecLen - 1] = 0;
            for (int j = 0; j < ecLen; j++) {
                rem[j] ^= gfMul(generator[j + 1], factor);
            }
        }
        byte[] out = new byte[ecLen];
        for (int i = 0; i < ecLen; i++) {
            out[i] = (byte) rem[i];
        }
        return out;
    }

    private int gfMul(int a, int b) {
        if (a == 0 || b == 0) return 0;
        return GF_EXP[GF_LOG[a] + GF_LOG[b]];
    }

    private void drawFunctionPatterns(boolean[][] m, boolean[][] isFunc, int size, int alignCenter) {
        // Finder patterns + separators
        drawFinder(m, isFunc, 0, 0, size);
        drawFinder(m, isFunc, size - 7, 0, size);
        drawFinder(m, isFunc, 0, size - 7, size);

        // Timing patterns
        for (int i = 8; i < size - 8; i++) {
            setFunc(m, isFunc, i, 6, i % 2 == 0);
            setFunc(m, isFunc, 6, i, i % 2 == 0);
        }

        // Alignment pattern (Versions 2..6 have a single alignment pattern at (alignCenter, alignCenter))
        if (alignCenter > 0) {
            for (int dy = -2; dy <= 2; dy++) {
                for (int dx = -2; dx <= 2; dx++) {
                    int dist = Math.max(Math.abs(dx), Math.abs(dy));
                    setFunc(m, isFunc, alignCenter + dx, alignCenter + dy, dist != 1);
                }
            }
        }

        // Dark module
        setFunc(m, isFunc, 8, size - 8, true);

        // Reserve format info areas
        for (int i = 0; i <= 8; i++) {
            if (i != 6) {
                isFunc[8][i] = true;
                isFunc[i][8] = true;
            }
        }
        for (int i = size - 8; i < size; i++) {
            isFunc[8][i] = true;
        }
        for (int i = size - 7; i < size; i++) {
            isFunc[i][8] = true;
        }
    }

    private void drawFinder(boolean[][] m, boolean[][] isFunc, int topX, int topY, int size) {
        for (int dy = -1; dy <= 7; dy++) {
            for (int dx = -1; dx <= 7; dx++) {
                int x = topX + dx;
                int y = topY + dy;
                if (x < 0 || x >= size || y < 0 || y >= size) continue;
                boolean dark = dx >= 0 && dx <= 6 && dy >= 0 && dy <= 6 &&
                        (dx == 0 || dx == 6 || dy == 0 || dy == 6 || (dx >= 2 && dx <= 4 && dy >= 2 && dy <= 4));
                setFunc(m, isFunc, x, y, dark);
            }
        }
    }

    private void setFunc(boolean[][] m, boolean[][] isFunc, int x, int y, boolean dark) {
        m[y][x] = dark;
        isFunc[y][x] = true;
    }

    private void placeDataBits(boolean[][] m, boolean[][] isFunc, byte[] codewords) {
        int size = m.length;
        int bitIdx = 0;
        int totalBits = codewords.length * 8;
        boolean upward = true;

        for (int right = size - 1; right >= 1; right -= 2) {
            if (right == 6) right = 5; // skip vertical timing column
            for (int vert = 0; vert < size; vert++) {
                int y = upward ? (size - 1 - vert) : vert;
                for (int j = 0; j < 2; j++) {
                    int x = right - j;
                    if (!isFunc[y][x]) {
                        boolean dark = false;
                        if (bitIdx < totalBits) {
                            dark = ((codewords[bitIdx >>> 3] >>> (7 - (bitIdx & 7))) & 1) != 0;
                            bitIdx++;
                        }
                        m[y][x] = dark;
                    }
                }
            }
            upward = !upward;
        }
    }

    private void applyMask(boolean[][] m, boolean[][] isFunc, int mask) {
        int size = m.length;
        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                if (isFunc[y][x]) continue;
                boolean invert = switch (mask) {
                    case 0 -> (x + y) % 2 == 0;
                    case 1 -> y % 2 == 0;
                    case 2 -> x % 3 == 0;
                    case 3 -> (x + y) % 3 == 0;
                    case 4 -> ((y / 2) + (x / 3)) % 2 == 0;
                    case 5 -> ((x * y) % 2) + ((x * y) % 3) == 0;
                    case 6 -> (((x * y) % 2) + ((x * y) % 3)) % 2 == 0;
                    case 7 -> (((x + y) % 2) + ((x * y) % 3)) % 2 == 0;
                    default -> false;
                };
                if (invert) {
                    m[y][x] = !m[y][x];
                }
            }
        }
    }

    private void drawFormatBits(boolean[][] m, int format) {
        int size = m.length;
        // Around top-left finder
        for (int i = 0; i <= 5; i++) m[8][i] = ((format >>> (14 - i)) & 1) != 0;
        m[8][7] = ((format >>> 8) & 1) != 0;
        m[8][8] = ((format >>> 7) & 1) != 0;
        m[7][8] = ((format >>> 6) & 1) != 0;
        for (int i = 0; i <= 5; i++) m[5 - i][8] = ((format >>> (5 - i)) & 1) != 0;

        // Bottom-left and top-right
        for (int i = 0; i <= 6; i++) m[size - 1 - i][8] = ((format >>> (14 - i)) & 1) != 0;
        for (int i = 0; i <= 7; i++) m[8][size - 8 + i] = ((format >>> (7 - i)) & 1) != 0;
    }

    private int computePenalty(boolean[][] m) {
        int size = m.length;
        int penalty = 0;
        // Rule 1: runs of 5+ same color in rows and cols
        for (int y = 0; y < size; y++) {
            int runRow = 1, runCol = 1;
            for (int x = 1; x < size; x++) {
                if (m[y][x] == m[y][x - 1]) {
                    runRow++;
                    if (runRow == 5) penalty += 3;
                    else if (runRow > 5) penalty += 1;
                } else {
                    runRow = 1;
                }
                if (m[x][y] == m[x - 1][y]) {
                    runCol++;
                    if (runCol == 5) penalty += 3;
                    else if (runCol > 5) penalty += 1;
                } else {
                    runCol = 1;
                }
            }
        }
        // Rule 2: 2x2 blocks
        for (int y = 0; y < size - 1; y++) {
            for (int x = 0; x < size - 1; x++) {
                boolean c = m[y][x];
                if (c == m[y][x + 1] && c == m[y + 1][x] && c == m[y + 1][x + 1]) {
                    penalty += 3;
                }
            }
        }
        return penalty;
    }

    private boolean[][] copyMatrix(boolean[][] src) {
        boolean[][] dst = new boolean[src.length][];
        for (int i = 0; i < src.length; i++) {
            dst[i] = Arrays.copyOf(src[i], src[i].length);
        }
        return dst;
    }
}
