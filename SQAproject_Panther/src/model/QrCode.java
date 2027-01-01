package model;

import java.nio.charset.StandardCharsets;

/**
 * A QR code of a short text, such as the address a phone opens to become the controller of a player. It is made by
 * the rules of the QR standard: the text as bytes, error correction of level L, sizes 1 to 5 (21 to 37 squares a
 * side, up to 106 bytes), and the mask that gives the calmest picture.
 */
public final class QrCode {

    /** The longest text, in bytes. */
    public static final int LONGEST = 106;

    /** For the sizes 1 to 5: how many bytes of text and count a code holds, and how many check bytes follow them. */
    private static final int[] DATA_BYTES = {19, 34, 55, 80, 108};
    private static final int[] CHECK_BYTES = {7, 10, 15, 20, 26};

    private final int size;
    private final boolean[][] dark;
    private final int mask;

    private QrCode(int size, boolean[][] dark, int mask) {
        this.size = size;
        this.dark = dark;
        this.mask = mask;
    }

    /**
     * @param text the text of the code
     * @return its QR code, with the mask that gives the calmest picture
     * @throws IllegalArgumentException if the text is longer than {@value #LONGEST} bytes
     */
    public static QrCode of(String text) {
        return of(text, -1);
    }

    /**
     * @param text the text of the code
     * @param mask the number of the mask to use, 0 to 7, or -1 for the one that gives the calmest picture
     * @return its QR code
     * @throws IllegalArgumentException if the text is longer than {@value #LONGEST} bytes
     */
    public static QrCode of(String text, int mask) {
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        int version = 0;
        // The text needs 4 bits for its kind and 8 for its length before its own bytes.
        while (version < DATA_BYTES.length && bytes.length + 2 > DATA_BYTES[version]) {
            version++;
        }
        if (version == DATA_BYTES.length) {
            throw new IllegalArgumentException("The text is too long for a QR code: " + bytes.length + " bytes");
        }
        int[] words = withCheckBytes(dataWords(bytes, DATA_BYTES[version]), CHECK_BYTES[version]);
        int side = 21 + 4 * version;
        boolean[][] fixed = new boolean[side][side];
        boolean[][] base = new boolean[side][side];
        drawFixedParts(base, fixed, version + 1);
        placeWords(base, fixed, words);
        QrCode best = null;
        int bestPenalty = Integer.MAX_VALUE;
        for (int m = 0; m < 8; m++) {
            if (mask >= 0 && m != mask) {
                continue;
            }
            boolean[][] tried = new boolean[side][side];
            for (int y = 0; y < side; y++) {
                for (int x = 0; x < side; x++) {
                    tried[y][x] = base[y][x] ^ (!fixed[y][x] && masked(m, x, y));
                }
            }
            drawFormat(tried, m);
            int penalty = penalty(tried);
            if (penalty < bestPenalty) {
                bestPenalty = penalty;
                best = new QrCode(side, tried, m);
            }
        }
        return best;
    }

    /**
     * @return how many squares a side has
     */
    public int size() {
        return size;
    }

    /**
     * @return the number of the mask of this code, 0 to 7
     */
    public int mask() {
        return mask;
    }

    /**
     * @param x the column, from 0
     * @param y the row, from 0
     * @return {@code true} if that square is dark
     */
    public boolean isDark(int x, int y) {
        return dark[y][x];
    }

    /**
     * @return the code as text, a line for every row: # for a dark square and a dot for a light one
     */
    public String rows() {
        StringBuilder text = new StringBuilder();
        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                text.append(dark[y][x] ? '#' : '.');
            }
            text.append('\n');
        }
        return text.toString();
    }

    // ------------------------------------------------------------------ the words of the code

    /** The kind of the text (bytes), its length, its bytes, the end mark and the filling up to the full length. */
    private static int[] dataWords(byte[] bytes, int length) {
        StringBuilder bits = new StringBuilder("0100");
        appendBits(bits, bytes.length, 8);
        for (byte b : bytes) {
            appendBits(bits, b & 0xFF, 8);
        }
        for (int i = 0; i < 4 && bits.length() < length * 8; i++) {
            bits.append('0');
        }
        while (bits.length() % 8 != 0) {
            bits.append('0');
        }
        for (int fill = 0; bits.length() < length * 8; fill++) {
            appendBits(bits, fill % 2 == 0 ? 0xEC : 0x11, 8);
        }
        int[] words = new int[length];
        for (int i = 0; i < length; i++) {
            words[i] = Integer.parseInt(bits.substring(i * 8, i * 8 + 8), 2);
        }
        return words;
    }

    private static void appendBits(StringBuilder bits, int value, int count) {
        for (int i = count - 1; i >= 0; i--) {
            bits.append((value >> i & 1) == 1 ? '1' : '0');
        }
    }

    /** Adds the check bytes of the Reed-Solomon code, which let a reader repair squares it cannot see. */
    private static int[] withCheckBytes(int[] data, int checkCount) {
        // Powers and logs of 2 in the field of the QR standard.
        int[] power = new int[512];
        int[] log = new int[256];
        int value = 1;
        for (int i = 0; i < 255; i++) {
            power[i] = value;
            log[value] = i;
            value <<= 1;
            if (value > 255) {
                value ^= 0x11D;
            }
        }
        for (int i = 255; i < 512; i++) {
            power[i] = power[i - 255];
        }
        int[] generator = new int[checkCount + 1];
        generator[0] = 1;
        for (int i = 0; i < checkCount; i++) {
            for (int j = i + 1; j > 0; j--) {
                generator[j] = generator[j - 1] ^ (generator[j] == 0 ? 0 : power[log[generator[j]] + i]);
            }
            generator[0] = generator[0] == 0 ? 0 : power[log[generator[0]] + i];
        }
        // The generator is kept lowest power first; the division wants it highest first.
        int[] rest = new int[checkCount];
        for (int word : data) {
            int factor = word ^ rest[0];
            System.arraycopy(rest, 1, rest, 0, checkCount - 1);
            rest[checkCount - 1] = 0;
            if (factor != 0) {
                for (int j = 0; j < checkCount; j++) {
                    int g = generator[checkCount - 1 - j];
                    if (g != 0) {
                        rest[j] ^= power[log[g] + log[factor]];
                    }
                }
            }
        }
        int[] all = new int[data.length + checkCount];
        System.arraycopy(data, 0, all, 0, data.length);
        System.arraycopy(rest, 0, all, data.length, checkCount);
        return all;
    }

    // ------------------------------------------------------------------ the picture

    /** The three corner squares with their light rims, the two dotted lines, the small square, and the dark dot. */
    private static void drawFixedParts(boolean[][] dark, boolean[][] fixed, int version) {
        int side = dark.length;
        for (int[] corner : new int[][]{{0, 0}, {side - 7, 0}, {0, side - 7}}) {
            for (int dy = -1; dy <= 7; dy++) {
                for (int dx = -1; dx <= 7; dx++) {
                    int x = corner[0] + dx;
                    int y = corner[1] + dy;
                    if (x < 0 || y < 0 || x >= side || y >= side) {
                        continue;
                    }
                    boolean ring = dx >= 0 && dx <= 6 && dy >= 0 && dy <= 6
                            && (dx == 0 || dx == 6 || dy == 0 || dy == 6 || dx >= 2 && dx <= 4 && dy >= 2 && dy <= 4);
                    dark[y][x] = ring;
                    fixed[y][x] = true;
                }
            }
        }
        for (int i = 8; i < side - 8; i++) {
            dark[6][i] = i % 2 == 0;
            fixed[6][i] = true;
            dark[i][6] = i % 2 == 0;
            fixed[i][6] = true;
        }
        if (version >= 2) {
            int middle = side - 7;
            for (int dy = -2; dy <= 2; dy++) {
                for (int dx = -2; dx <= 2; dx++) {
                    dark[middle + dy][middle + dx] = Math.max(Math.abs(dx), Math.abs(dy)) != 1;
                    fixed[middle + dy][middle + dx] = true;
                }
            }
        }
        dark[side - 8][8] = true;
        fixed[side - 8][8] = true;
        // The places of the format bits, which are written once the mask is known.
        for (int i = 0; i < 9; i++) {
            fixed[8][i] = true;
            fixed[i][8] = true;
        }
        for (int i = 0; i < 8; i++) {
            fixed[8][side - 1 - i] = true;
            fixed[side - 1 - i][8] = true;
        }
    }

    /** Lays the bits of the words in the free squares: two columns at a time from the right, going up and down. */
    private static void placeWords(boolean[][] dark, boolean[][] fixed, int[] words) {
        int side = dark.length;
        int bit = 0;
        int total = words.length * 8;
        boolean upward = true;
        for (int right = side - 1; right >= 1; right -= 2) {
            if (right == 6) {
                right = 5;
            }
            for (int step = 0; step < side; step++) {
                int y = upward ? side - 1 - step : step;
                for (int column = 0; column < 2; column++) {
                    int x = right - column;
                    if (fixed[y][x]) {
                        continue;
                    }
                    boolean on = bit < total && (words[bit / 8] >> (7 - bit % 8) & 1) == 1;
                    dark[y][x] = on;
                    bit++;
                }
            }
            upward = !upward;
        }
    }

    private static boolean masked(int mask, int x, int y) {
        return switch (mask) {
            case 0 -> (x + y) % 2 == 0;
            case 1 -> y % 2 == 0;
            case 2 -> x % 3 == 0;
            case 3 -> (x + y) % 3 == 0;
            case 4 -> (y / 2 + x / 3) % 2 == 0;
            case 5 -> x * y % 2 + x * y % 3 == 0;
            case 6 -> (x * y % 2 + x * y % 3) % 2 == 0;
            default -> ((x + y) % 2 + x * y % 3) % 2 == 0;
        };
    }

    /** Writes the 15 format bits (the level of error correction and the mask, with their own check) twice. */
    private static void drawFormat(boolean[][] dark, int mask) {
        int side = dark.length;
        // Level L is 01; then the three bits of the mask.
        int data = 1 << 3 | mask;
        int rest = data;
        for (int i = 0; i < 10; i++) {
            rest = rest << 1 ^ (rest >> 9) * 0x537;
        }
        int bits = (data << 10 | rest) ^ 0x5412;
        for (int i = 0; i <= 5; i++) {
            dark[i][8] = (bits >> i & 1) == 1;
        }
        dark[7][8] = (bits >> 6 & 1) == 1;
        dark[8][8] = (bits >> 7 & 1) == 1;
        dark[8][7] = (bits >> 8 & 1) == 1;
        for (int i = 9; i < 15; i++) {
            dark[8][14 - i] = (bits >> i & 1) == 1;
        }
        for (int i = 0; i < 8; i++) {
            dark[8][side - 1 - i] = (bits >> i & 1) == 1;
        }
        for (int i = 8; i < 15; i++) {
            dark[side - 15 + i][8] = (bits >> i & 1) == 1;
        }
        dark[side - 8][8] = true;
    }

    /** The four rules of the standard that say how restless a picture is; the mask with the fewest points wins. */
    private static int penalty(boolean[][] dark) {
        int side = dark.length;
        int points = 0;
        // Five or more squares of one color in a row or a column.
        for (int a = 0; a < side; a++) {
            for (int rows = 0; rows < 2; rows++) {
                int run = 1;
                for (int b = 1; b < side; b++) {
                    boolean now = rows == 0 ? dark[a][b] : dark[b][a];
                    boolean before = rows == 0 ? dark[a][b - 1] : dark[b - 1][a];
                    if (now == before) {
                        run++;
                        if (run == 5) {
                            points += 3;
                        } else if (run > 5) {
                            points++;
                        }
                    } else {
                        run = 1;
                    }
                }
            }
        }
        // Blocks of two by two squares of one color.
        for (int y = 0; y < side - 1; y++) {
            for (int x = 0; x < side - 1; x++) {
                boolean color = dark[y][x];
                if (color == dark[y][x + 1] && color == dark[y + 1][x] && color == dark[y + 1][x + 1]) {
                    points += 3;
                }
            }
        }
        // The pattern of a corner square (dark, light, three dark, light, dark) with four light squares beside it.
        boolean[] patternA = {true, false, true, true, true, false, true, false, false, false, false};
        boolean[] patternB = {false, false, false, false, true, false, true, true, true, false, true};
        for (int a = 0; a < side; a++) {
            for (int b = 0; b + 11 <= side; b++) {
                for (int rows = 0; rows < 2; rows++) {
                    boolean matchA = true;
                    boolean matchB = true;
                    for (int k = 0; k < 11; k++) {
                        boolean color = rows == 0 ? dark[a][b + k] : dark[b + k][a];
                        matchA &= color == patternA[k];
                        matchB &= color == patternB[k];
                    }
                    if (matchA) {
                        points += 40;
                    }
                    if (matchB) {
                        points += 40;
                    }
                }
            }
        }
        // How far the share of dark squares is from one half.
        int darkCount = 0;
        for (boolean[] row : dark) {
            for (boolean square : row) {
                if (square) {
                    darkCount++;
                }
            }
        }
        int percent = darkCount * 100 / (side * side);
        points += Math.abs(percent - 50) / 5 * 10;
        return points;
    }
}
