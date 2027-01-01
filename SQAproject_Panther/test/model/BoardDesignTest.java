package model;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.SplittableRandom;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests of the boards of the board editor: a design is read off a board and put on another one, it counts its special
 * squares, it travels as a share code and as a board file, the library keeps saved boards, and a match is played and
 * saved on it.
 */
class BoardDesignTest {

    @TempDir
    Path folder;

    private static Board board(long seed) {
        return Board.build(Game.Level.MEDIUM, Board.Seat.forPlayers(2), new SplittableRandom(seed));
    }

    /**
     * A design read off one board and put on another makes the second board the same, and leaves the start squares
     * and the arrows where the level puts them.
     */
    @Test
    void aDesignCarriesABoardToAnotherBoard() {
        Board first = board(1);
        Board second = board(2);
        BoardDesign design = BoardDesign.of("Haifa Run", first);
        boolean differentBefore = !BoardDesign.of("x", second).squares().equals(design.squares());
        List<Square.Type> fixedBefore = second.sharedTrack().stream().map(Square::type)
                .filter(t -> t == Square.Type.START || t == Square.Type.ARROW).toList();
        design.applyTo(second);
        List<Square.Type> fixedAfter = second.sharedTrack().stream().map(Square::type)
                .filter(t -> t == Square.Type.START || t == Square.Type.ARROW).toList();
        assertAll(
                () -> assertTrue(differentBefore, "two boards of a level are laid out differently"),
                () -> assertEquals(design.squares(), BoardDesign.of("x", second).squares()),
                () -> assertEquals(fixedBefore, fixedAfter),
                () -> assertEquals(first.sharedTrack().size(), design.squares().length()),
                () -> assertEquals(Game.Level.MEDIUM.questionSquares(), design.questions()),
                () -> assertEquals(Game.Level.MEDIUM.surpriseSquares(), design.surprises()),
                () -> assertEquals(Game.Level.MEDIUM.protectionSquares(), design.stars()),
                () -> assertTrue(design.isPlayable()),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> design.applyTo(Board.build(Game.Level.HARD, new SplittableRandom(1)))));
    }

    /**
     * A board with more special squares than its level has cannot be played; a name must be there and not too long.
     */
    @Test
    void theNumbersOfTheLevelAndTheName() {
        BoardDesign design = BoardDesign.of("Haifa Run", board(1));
        int plain = design.squares().indexOf(BoardDesign.PLAIN);
        String oneMore = design.squares().substring(0, plain) + BoardDesign.STAR + design.squares().substring(plain + 1);
        BoardDesign tooMany = new BoardDesign("Too many", Game.Level.MEDIUM, oneMore);
        BoardDesign fewer = new BoardDesign("Fewer", Game.Level.MEDIUM,
                design.squares().replaceFirst("\\*", "."));
        assertAll(
                () -> assertFalse(tooMany.isPlayable(), "one star more than the level has"),
                () -> assertTrue(fewer.isPlayable(), "fewer special squares are fine"),
                () -> assertEquals(design.stars() - 1, fewer.stars()),
                () -> assertEquals("Haifa Run", new BoardDesign("  Haifa Run ", Game.Level.EASY, "..").name()),
                () -> assertThrows(IllegalArgumentException.class, () -> new BoardDesign(" ", Game.Level.EASY, "..")),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new BoardDesign("x".repeat(BoardDesign.MAX_NAME + 1), Game.Level.EASY, "..")),
                () -> assertThrows(IllegalArgumentException.class, () -> new BoardDesign("Bad", Game.Level.EASY, ".?")),
                () -> assertEquals(design, BoardDesign.decode(design.encode())),
                () -> assertThrows(IllegalArgumentException.class, () -> BoardDesign.decode("no board here")));
    }

    /**
     * A share code brings the same board back, typed in small letters and without dashes too, and one wrong sign is
     * noticed.
     */
    @Test
    void aShareCodeBringsTheBoardBack() {
        BoardDesign design = BoardDesign.of("Haifa Run", board(3));
        String code = design.shareCode();
        BoardDesign back = BoardDesign.fromShareCode(code, "From a friend");
        BoardDesign typed = BoardDesign.fromShareCode(code.toLowerCase().replace("-", " "), "Typed");
        char last = code.charAt(code.length() - 1);
        String wrong = code.substring(0, code.length() - 1) + (last == 'A' ? 'B' : 'A');
        assertAll(
                () -> assertTrue(code.startsWith(BoardDesign.CODE_START)),
                () -> assertTrue(code.matches("BRD-[A-Z2-9]{1,4}(-[A-Z2-9]{1,4})*"), code),
                () -> assertEquals(design.squares(), back.squares()),
                () -> assertEquals(design.level(), back.level()),
                () -> assertEquals("From a friend", back.name()),
                () -> assertEquals(design.squares(), typed.squares()),
                () -> assertThrows(IllegalArgumentException.class, () -> BoardDesign.fromShareCode(wrong, "x")),
                () -> assertThrows(IllegalArgumentException.class, () -> BoardDesign.fromShareCode("HELLO", "x")),
                () -> assertThrows(IllegalArgumentException.class, () -> BoardDesign.fromShareCode("", "x")));
    }

    /**
     * The library keeps saved boards: the same name replaces, Keep both gives the next free number, and a board file
     * brings its boards back.
     */
    @Test
    void theLibraryKeepsAndExportsBoards() throws Exception {
        BoardLibrary library = new BoardLibrary(folder);
        BoardDesign first = BoardDesign.of("Haifa Run", board(1));
        BoardDesign other = BoardDesign.of("Haifa Run", board(2));
        boolean emptyAtStart = library.boards().isEmpty();
        library.save(first);
        library.save(other);
        int afterReplace = library.boards().size();
        BoardDesign kept = library.saveAsNew(first);
        BoardDesign third = library.saveAsNew(first);
        Path file = folder.resolve("haifa_run" + BoardLibrary.EXTENSION);
        BoardLibrary.export(file, library.boards());
        List<BoardDesign> read = BoardLibrary.read(file);
        Path notABoard = folder.resolve("notes.txt");
        Files.writeString(notABoard, "just some notes");
        assertAll(
                () -> assertTrue(emptyAtStart),
                () -> assertEquals(1, afterReplace, "the same name replaces the saved board"),
                () -> assertEquals(other.squares(), library.find("haifa run").orElseThrow().squares()),
                () -> assertEquals("Haifa Run 2", kept.name()),
                () -> assertEquals("Haifa Run 3", third.name()),
                () -> assertEquals(List.of("Haifa Run", "Haifa Run 2", "Haifa Run 3"),
                        library.boards().stream().map(BoardDesign::name).toList()),
                () -> assertEquals(library.boards(), read),
                () -> assertThrows(IllegalArgumentException.class, () -> BoardLibrary.read(notABoard)));
    }

    /**
     * A match on a board of the editor is played on exactly that board, also after it was saved and opened again; a
     * test game takes a whole board at once.
     */
    @Test
    void aMatchIsPlayedAndSavedOnTheBoard() {
        BoardDesign design = BoardDesign.of("Haifa Run", board(5));
        List<Player.Setup> players = List.of(new Player.Setup("Dana", Player.Color.PRESETS.get(0)),
                new Player.Setup("Omar", Player.Color.PRESETS.get(1)));
        Game game = SavedGame.newGame(Game.Level.MEDIUM, Game.Mode.CLASSIC, false, false, design, players,
                QuestionBank.startingQuestions());
        Path file = folder.resolve("match.panther");
        assertTrue(SavedGame.save(game, file));
        Game opened = SavedGame.open(file).orElseThrow().rebuild();
        Game test = Game.testGame(Game.Level.MEDIUM, board(9), players,
                Dice.forLevel(Game.Level.MEDIUM, new SplittableRandom(1)),
                new Dice.Boosted(new SplittableRandom(1), Dice.ULTRA_BOOST_FACES),
                level -> QuestionBank.startingQuestions().get(0), () -> Surprise.BACK_THREE, new SplittableRandom(9),
                java.time.Clock.systemUTC());
        Game.TestControls.Outcome applied = test.testControls().applyDesign(design);
        Game.TestControls.Outcome wrongLevel = test.testControls()
                .applyDesign(BoardDesign.of("Hard one", Board.build(Game.Level.HARD, new SplittableRandom(1))));
        assertAll(
                () -> assertEquals(design.squares(), BoardDesign.of("x", game.board()).squares()),
                () -> assertEquals(design.squares(), BoardDesign.of("x", opened.board()).squares()),
                () -> assertEquals(Game.TestControls.Outcome.DONE, applied),
                () -> assertEquals(design.squares(), BoardDesign.of("x", test.board()).squares()),
                () -> assertEquals(Game.TestControls.Outcome.DOES_NOT_FIT, wrongLevel),
                () -> assertThrows(IllegalArgumentException.class, () -> SavedGame.newGame(Game.Level.HARD,
                        Game.Mode.CLASSIC, false, false, design, players, QuestionBank.startingQuestions())));
    }
}
