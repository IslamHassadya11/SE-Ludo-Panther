package controller;

import model.BoardDesign;
import model.BoardLibrary;
import model.Game;
import model.Player;
import model.Square;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import view.BoardEditorPanel;
import view.GamePanel;

import javax.swing.SwingUtilities;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests of the board editor: a tool changes a square of the test game, a board never gets more of a kind than its
 * level has, Save keeps the board in the library under its name, Play it hands the board and the players on, and only
 * the logged-in admin can edit.
 */
class BoardEditorControllerTest {

    private static final List<Player.Setup> PLAYERS = List.of(new Player.Setup("Dana", Player.Color.PRESETS.get(0)),
            new Player.Setup("Omar", Player.Color.PRESETS.get(1)));

    @TempDir
    Path folder;

    private final List<String> hosted = new ArrayList<>();
    private BoardDesign played;
    private List<Player.Setup> playedBy = List.of();

    private BoardEditorController editor(BoardLibrary library) {
        return new BoardEditorController(AdminController.instance().admin(), library, new BoardEditorController.Host() {
            @Override
            public void showTestPanel() {
                hosted.add("test panel");
            }

            @Override
            public void play(BoardDesign design, List<Player.Setup> setups) {
                hosted.add("play");
                played = design;
                playedBy = setups;
            }
        });
    }

    private static Game testGame() {
        java.util.SplittableRandom rng = new java.util.SplittableRandom(7);
        model.Board board = model.Board.build(Game.Level.MEDIUM, model.Board.Seat.forPlayers(2), rng);
        return Game.testGame(Game.Level.MEDIUM, board, PLAYERS, model.Dice.forLevel(Game.Level.MEDIUM, rng),
                new model.Dice.Boosted(rng, model.Dice.ULTRA_BOOST_FACES),
                level -> model.QuestionBank.startingQuestions().get(0), () -> model.Surprise.BACK_THREE, rng,
                java.time.Clock.systemUTC());
    }

    private static Square plainSquare(Game game) {
        return game.board().sharedTrack().stream().filter(s -> s.type() == Square.Type.REGULAR).findFirst()
                .orElseThrow();
    }

    private static Square squareOf(Game game, Square.Type type) {
        return game.board().sharedTrack().stream().filter(s -> s.type() == type).findFirst().orElseThrow();
    }

    /**
     * The eraser makes room, a tool then puts its kind on a plain square, and a kind that is full is refused with a
     * line that says so.
     */
    @Test
    void aToolChangesASquareAndTheLevelKeepsItsNumbers() throws Exception {
        ControllerTestData.logIn();
        Game game = testGame();
        List<Object> seen = new ArrayList<>();
        SwingUtilities.invokeAndWait(() -> {
            BoardEditorController editor = editor(new BoardLibrary(folder));
            GamePanel screen = new GamePanel();
            screen.bind(game.state(), 1);
            editor.open(screen, game);
            int stars = BoardDesign.of("b", game.board()).stars();
            // The level's stars are all on the board: one more is refused.
            editor.squareChosen(plainSquare(game), Square.Type.STAR, null);
            seen.add(BoardDesign.of("b", game.board()).stars() == stars);
            seen.add(editor.side() != null);
            // After one is erased, a star fits again.
            editor.squareChosen(squareOf(game, Square.Type.STAR), Square.Type.REGULAR, null);
            seen.add(BoardDesign.of("b", game.board()).stars() == stars - 1);
            Square plain = plainSquare(game);
            int place = game.board().sharedTrack().indexOf(plain);
            editor.squareChosen(plain, Square.Type.STAR, null);
            seen.add(game.board().sharedTrack().get(place).type());
            // A question square changes its level in place: that adds nothing, so it is allowed while full.
            Square question = squareOf(game, Square.Type.QUESTION);
            int questionAt = game.board().sharedTrack().indexOf(question);
            Game.Level other = question.questionLevel() == Game.Level.HARD ? Game.Level.EASY : Game.Level.HARD;
            editor.squareChosen(question, Square.Type.QUESTION, other);
            seen.add(game.board().sharedTrack().get(questionAt).questionLevel() == other);
            // A start square stays as it is.
            Square start = squareOf(game, Square.Type.START);
            editor.squareChosen(start, Square.Type.REGULAR, null);
            seen.add(squareOf(game, Square.Type.START) == start);
            editor.testPanelChosen();
            seen.add(editor.isOpen());
            editor.close();
            seen.add(editor.isOpen());
            screen.unbind();
        });
        assertAll(
                () -> assertEquals(true, seen.get(0), "a kind that is full is refused"),
                () -> assertEquals(true, seen.get(1)),
                () -> assertEquals(true, seen.get(2), "the eraser takes a star away"),
                () -> assertEquals(Square.Type.STAR, seen.get(3), "then a star fits again"),
                () -> assertEquals(true, seen.get(4), "a question square changes its level in place"),
                () -> assertEquals(true, seen.get(5), "a start square stays"),
                () -> assertEquals(List.of("test panel"), hosted),
                () -> assertEquals(true, seen.get(6), "the host decides when the editor closes"),
                () -> assertEquals(false, seen.get(7)));
    }

    /**
     * Save keeps the board under its name, a name that is empty is refused, and Play it hands on the board and the
     * players of the test game.
     */
    @Test
    void saveKeepsTheBoardAndPlayItHandsItOn() throws Exception {
        ControllerTestData.logIn();
        Game game = testGame();
        BoardLibrary library = new BoardLibrary(folder);
        SwingUtilities.invokeAndWait(() -> {
            BoardEditorController editor = editor(library);
            GamePanel screen = new GamePanel();
            screen.bind(game.state(), 1);
            editor.open(screen, game);
            editor.saveChosen("   ");
            editor.saveChosen("Haifa Run");
            editor.playChosen("Haifa Run");
            editor.close();
            screen.unbind();
        });
        assertAll(
                () -> assertEquals(List.of("Haifa Run"), library.boards().stream().map(BoardDesign::name).toList(),
                        "a board without a name is not saved"),
                () -> assertEquals(BoardDesign.of("x", game.board()).squares(), library.boards().get(0).squares()),
                () -> assertEquals(List.of("play"), hosted),
                () -> assertEquals("Haifa Run", played.name()),
                () -> assertEquals(List.of("Dana", "Omar"), playedBy.stream().map(Player.Setup::name).toList()),
                () -> assertEquals(PLAYERS.get(1).color(), playedBy.get(1).color()));
    }

    /**
     * A guest cannot edit: after the admin logged out the tools change nothing and nothing is saved.
     */
    @Test
    void onlyTheAdminEdits() throws Exception {
        ControllerTestData.logIn();
        Game game = testGame();
        BoardLibrary library = new BoardLibrary(folder);
        String before = BoardDesign.of("x", game.board()).squares();
        SwingUtilities.invokeAndWait(() -> {
            BoardEditorController editor = editor(library);
            GamePanel screen = new GamePanel();
            screen.bind(game.state(), 1);
            editor.open(screen, game);
            AdminController.instance().admin().enterAsGuest();
            editor.squareChosen(squareOf(game, Square.Type.STAR), Square.Type.REGULAR, null);
            editor.saveChosen("Haifa Run");
            editor.playChosen("Haifa Run");
            editor.close();
            screen.unbind();
        });
        assertAll(
                () -> assertEquals(before, BoardDesign.of("x", game.board()).squares()),
                () -> assertTrue(library.boards().isEmpty()),
                () -> assertTrue(hosted.isEmpty()));
    }

    /**
     * The picture of a board that comes in is drawn from a match of four players on exactly that board.
     */
    @Test
    void thePreviewShowsTheBoard() {
        ControllerTestData.logIn();
        BoardDesign design = BoardDesign.of("Haifa Run", testGame().board());
        Game.State preview = BoardEditorController.preview(design);
        assertAll(
                () -> assertEquals(design.squares(), BoardDesign.of("x", preview.board()).squares()),
                () -> assertEquals(4, preview.players().size()));
    }
}
