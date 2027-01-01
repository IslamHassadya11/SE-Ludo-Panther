package model;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.Optional;
import java.util.SplittableRandom;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests of the boards the server keeps for short share codes: a board gets six signs, the same board the same six,
 * the signs lead back to the board also after the server started again, and what is no board gets no code.
 */
class SharedBoardsTest {

    @TempDir
    Path folder;

    private static String shareCode(long seed, Game.Level level) {
        return BoardDesign.of("Board " + seed, Board.build(level, new SplittableRandom(seed))).shareCode();
    }

    @Test
    void aBoardGetsAShortCodeThatLeadsBackToIt() {
        SharedBoards boards = new SharedBoards(folder, new SplittableRandom(4));
        String first = shareCode(1, Game.Level.MEDIUM);
        String second = shareCode(2, Game.Level.HARD);
        Optional<String> made = boards.put(first);
        Optional<String> again = boards.put(first.toLowerCase(java.util.Locale.ROOT).replace("-", " "));
        Optional<String> other = boards.put(second);
        Optional<String> noBoard = boards.put("BRD-NOT-A-BOARD");
        Optional<String> empty = boards.put("");
        String typed = made.orElseThrow().substring(0, 3).toLowerCase(java.util.Locale.ROOT) + " - "
                + made.orElseThrow().substring(3);
        SharedBoards reopened = new SharedBoards(folder);
        assertAll(
                () -> assertEquals(SharedBoards.CODE_LENGTH, made.orElseThrow().length()),
                () -> assertTrue(SharedBoards.looksShort(made.orElseThrow())),
                () -> assertEquals(made, again, "the same board gets the same short code"),
                () -> assertNotEquals(made, other),
                () -> assertEquals(Optional.empty(), noBoard),
                () -> assertEquals(Optional.empty(), empty),
                () -> assertEquals(2, boards.count()),
                () -> assertEquals(SharedBoards.tidy(first), boards.get(typed).orElseThrow(),
                        "small letters, spaces and dashes are fine"),
                () -> assertEquals(BoardDesign.fromShareCode(first, "x").squares(),
                        BoardDesign.fromShareCode(reopened.get(made.orElseThrow()).orElseThrow(), "x").squares(),
                        "the board comes back the same after the server started again"),
                () -> assertEquals(2, reopened.count()),
                () -> assertEquals(Optional.empty(), reopened.get("ZZZZZZ")),
                () -> assertFalse(SharedBoards.looksShort(first), "a long share code is not a short one"),
                () -> assertFalse(SharedBoards.looksShort("ABC10O"), "0, 1 and O are no signs of a code"));
    }
}
