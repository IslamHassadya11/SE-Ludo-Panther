package model;

import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.Set;
import java.util.SplittableRandom;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests of the look the admin gives a board in the board editor: it is kept as a short text, it travels with the
 * board in a line and not in a share code, a damaged text gives no look, and it never changes what is on the squares.
 */
class BoardLookTest {

    private static Board board(long seed) {
        return Board.build(Game.Level.MEDIUM, Board.Seat.forPlayers(2), new SplittableRandom(seed));
    }

    /**
     * A look with kinds, painted squares and pictures is the same look after it was written and read back.
     */
    @Test
    void aLookIsReadBackAsItWasWritten() {
        BoardLook look = BoardLook.NONE.withKind(BoardLook.Kind.PLAIN, 0x1FA7A0)
                .withKind(BoardLook.Kind.FRAME, 0xFF9F1C).withSquare(5, 0xFF4FB8, true).withSquare(9, 0x38BDF8, false);
        BoardLook back = BoardLook.decode(look.encode());
        assertAll(
                () -> assertEquals(look, back),
                () -> assertEquals(0x1FA7A0, back.kind(BoardLook.Kind.PLAIN).orElseThrow()),
                () -> assertTrue(back.kind(BoardLook.Kind.STAR).isEmpty()),
                () -> assertEquals(0xFF4FB8, back.paint(5).orElseThrow()),
                () -> assertTrue(back.hasPicture(5)),
                () -> assertFalse(back.hasPicture(9)),
                () -> assertFalse(look.encode().contains("|"), "the text fits into the line of a board"),
                () -> assertEquals("", BoardLook.NONE.encode()),
                () -> assertTrue(BoardLook.decode("").isNone()));
    }

    /**
     * Clearing a square or a kind takes it out of the look; a look with nothing left is no look.
     */
    @Test
    void clearingTakesThePaintOff() {
        BoardLook look = BoardLook.NONE.withKind(BoardLook.Kind.STAR, 0xFFD23F).withSquare(3, 0xE5484D, true);
        BoardLook cleared = look.withSquare(3, null, false).withKind(BoardLook.Kind.STAR, null);
        assertAll(
                () -> assertFalse(look.isNone()),
                () -> assertTrue(cleared.isNone()),
                () -> assertEquals(BoardLook.NONE, cleared));
    }

    /**
     * A text that is not a look gives no look instead of an error, and squares a board does not have are dropped.
     */
    @Test
    void aDamagedLookGivesNoLookAndFarSquaresAreDropped() {
        BoardLook far = new BoardLook(Map.of(), Map.of(4, 0x123456, 300, 0x654321), Set.of(4, 300, -2));
        assertAll(
                () -> assertTrue(BoardLook.decode("not a look at all").isNone()),
                () -> assertTrue(BoardLook.decode("P12;x:y;z").isNone()),
                () -> assertEquals(Set.of(4), far.fitting(100).pictures()),
                () -> assertEquals(Map.of(4, 0x123456), far.fitting(100).paints()),
                () -> assertSame(far, far.fitting(400)));
    }

    /**
     * The look travels with the board in its line, in its share code and through a board put on another board; a
     * line and a share code without a look are read as before.
     */
    @Test
    void theLookTravelsWithTheBoardAndItsShareCode() {
        Board first = board(1);
        BoardLook look = BoardLook.NONE.withKind(BoardLook.Kind.QUESTION, 0x8B5CF6).withSquare(7, 0x2EE66B, true);
        first.setLook(look);
        BoardDesign design = BoardDesign.of("Painted", first);
        BoardDesign fromLine = BoardDesign.decode(design.encode());
        BoardDesign fromCode = BoardDesign.fromShareCode(design.shareCode(), "Painted");
        Board second = board(2);
        design.applyTo(second);
        BoardDesign plain = new BoardDesign("Plain", Game.Level.EASY, "..*.");
        assertAll(
                () -> assertEquals(look, design.look()),
                () -> assertEquals(design, fromLine),
                () -> assertEquals(4, design.encode().split("\\|", -1).length),
                () -> assertEquals(look, fromCode.look(), "a share code carries the look of the board too"),
                () -> assertTrue(BoardDesign.fromShareCode(plain.shareCode(), "Plain").look().isNone()),
                () -> assertFalse(plain.shareCode().contains("~"), "a board without a look has the code it always had"),
                () -> assertEquals(design.squares(), fromCode.squares()),
                () -> assertEquals(look, second.look()),
                () -> assertEquals(3, plain.encode().split("\\|", -1).length, "a board without a look is written as before"),
                () -> assertEquals(plain, BoardDesign.decode("Plain|EASY|..*.")),
                () -> assertEquals(look, design.named("Other").look()));
    }

    /**
     * Setting a look on a board changes how it is drawn (the board counts a change) and nothing on its squares.
     */
    @Test
    void aLookChangesOnlyTheDrawing() {
        Board board = board(3);
        String before = BoardDesign.of("x", board).squares();
        int changes = board.changes();
        board.setLook(BoardLook.NONE.withKind(BoardLook.Kind.PLAIN, 0x1FA7A0));
        assertAll(
                () -> assertEquals(before, BoardDesign.of("x", board).squares()),
                () -> assertTrue(board.changes() > changes),
                () -> assertFalse(board.look().isNone()));
        board.setLook(null);
        assertTrue(board.look().isNone());
    }
}
