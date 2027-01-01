package model;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests of the QR code a phone scans to become the controller of a player: the picture of a known address is the
 * same, square for square, as the one a QR library makes; the code grows with the text; every mask keeps the fixed
 * parts; and a text that is too long is refused.
 */
class QrCodeTest {

    /** The code of this address as the Python library "qrcode" makes it (error correction L, mask 2). */
    private static final String ADDRESS = "https://151.145.80.235/phone?c=K7Q2F9";
    private static final List<String> EXPECTED = List.of(
            "#######..#...##..###..#######",
            "#.....#.##.##..#.#..#.#.....#",
            "#.###.#..###..#.#...#.#.###.#",
            "#.###.#.##.#...#.#..#.#.###.#",
            "#.###.#...#.##.##..#..#.###.#",
            "#.....#.#.#..###..#.#.#.....#",
            "#######.#.#.#.#.#.#.#.#######",
            "............##....##.........",
            "#####.#####.#.####..##.#.#.#.",
            "#.#.##...#.......###..#.#...#",
            "...####.##.##..##.#..#.......",
            "..##.#..####..##..##...#.#.#.",
            "...#..####.#...###..##...##..",
            "##......#.#.########..#.#...#",
            "#.##..#.#.#..#####.....####..",
            ".#..#...##..##..#..###..#..#.",
            ".#.#.##..##.#.####.#.#.#.##..",
            "##.##..#.........###..#.#.#.#",
            "#....###.####..###.....##.#..",
            "#..#.#.#####..#...#....##..#.",
            "#.###.##...#.....#..#####.###",
            "........##..#####.###...#####",
            "#######.#....####..##.#.###..",
            "#.....#...#.##.##...#...#....",
            "#.###.#.##..#.#.###.#####.#..",
            "#.###.#.#.#......#...#.#.####",
            "#.###.#.#####..###..###.####.",
            "#.....#.####..#....##.###..#.",
            "#######.#..#...#.#...##.###..");

    @Test
    void theCodeOfAnAddressIsTheSameAsTheOneOfAQrLibrary() {
        QrCode code = QrCode.of(ADDRESS);
        assertAll(
                () -> assertEquals(2, code.mask(), "the mask that gives the calmest picture"),
                () -> assertEquals(29, code.size()),
                () -> assertEquals(String.join("\n", EXPECTED) + "\n", code.rows()),
                () -> assertTrue(code.isDark(0, 0)),
                () -> assertFalse(code.isDark(1, 1)));
    }

    /**
     * The code is as small as the text allows; with every mask the three corner squares, the dotted lines and the
     * dark dot stay where they are; the longest text fits, one byte more does not.
     */
    @Test
    void sizesMasksAndTheLongestText() {
        int[] sizes = {QrCode.of("a".repeat(17)).size(), QrCode.of("a".repeat(18)).size(),
                QrCode.of("a".repeat(53)).size(), QrCode.of("a".repeat(78)).size(),
                QrCode.of("a".repeat(QrCode.LONGEST)).size()};
        boolean fixedPartsStay = true;
        for (int mask = 0; mask < 8; mask++) {
            QrCode code = QrCode.of(ADDRESS, mask);
            int last = code.size() - 1;
            fixedPartsStay &= code.mask() == mask && code.isDark(0, 0) && code.isDark(6, 6) && code.isDark(3, 3)
                    && !code.isDark(7, 7) && code.isDark(last, 0) && code.isDark(0, last) && code.isDark(8, last - 7)
                    && code.isDark(8, 6) && !code.isDark(9, 6) && code.isDark(10, 6) && code.isDark(6, 8);
        }
        boolean stays = fixedPartsStay;
        assertAll(
                () -> assertEquals(List.of(21, 25, 29, 33, 37), List.of(sizes[0], sizes[1], sizes[2], sizes[3],
                        sizes[4])),
                () -> assertTrue(stays),
                () -> assertNotEquals(QrCode.of(ADDRESS, 0).rows(), QrCode.of(ADDRESS, 1).rows()),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> QrCode.of("a".repeat(QrCode.LONGEST + 1))));
    }
}
