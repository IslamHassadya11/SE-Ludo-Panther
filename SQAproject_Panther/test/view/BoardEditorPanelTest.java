package view;

import model.BoardDesign;
import model.Game;
import model.Square;
import org.junit.jupiter.api.Test;

import javax.swing.*;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests of the panels of the board editor: the tools show how many of each kind are on the board, a click on the
 * board goes on with the chosen tool and question level, the side shows whether the board is ready and its share
 * code, and its keys tell the listener.
 */
class BoardEditorPanelTest {

    /** Keeps what the panels told their listener. */
    private static final class Heard implements BoardEditorPanel.Listener {
        private final List<String> said = new ArrayList<>();

        @Override
        public void squareChosen(Square square, Square.Type type, Game.Level questionLevel) {
            said.add("square " + type + " " + (questionLevel == null ? null : questionLevel.name()));
        }

        @Override
        public void testPanelChosen() {
            said.add("test panel");
        }

        @Override
        public void saveChosen(String name) {
            said.add("save " + name);
        }

        @Override
        public void playChosen(String name) {
            said.add("play " + name);
        }

        @Override
        public void exportChosen(String name) {
            said.add("export " + name);
        }

        @Override
        public void codeChosen(String name) {
            said.add("code " + name);
        }

        @Override
        public void importFileChosen() {
            said.add("import file");
        }

        @Override
        public void importCodeChosen() {
            said.add("import code");
        }
    }

    /**
     * The tools count what is on the board, and a click on a square goes on with the tool and the level chosen.
     */
    @Test
    void theToolsCountAndPassTheChoiceOn() throws Exception {
        Assets.Texts.setLanguage(Assets.Texts.Language.ENGLISH);
        Game game = AllScreensTest.testGame(Game.Level.MEDIUM);
        Heard heard = new Heard();
        List<Object> seen = new ArrayList<>();
        SwingUtilities.invokeAndWait(() -> {
            BoardEditorPanel.Tools tools = new BoardEditorPanel.Tools(game.state(), heard);
            Square square = game.board().sharedTrack().get(5);
            seen.add(tools.counts());
            seen.add(tools.keys().size());
            tools.squareClicked(square);
            // Hard is the last level key; choosing a level chooses the question tool.
            tools.keys().get(3).doClick();
            tools.keys().get(tools.keys().size() - 1).doClick();
            seen.add(tools.tool());
            tools.squareClicked(square);
            tools.keys().get(2).doClick();
            tools.squareClicked(square);
            tools.keys().get(3).doClick();
            tools.squareClicked(square);
            // The board changes: the count follows.
            Square star = game.board().sharedTrack().stream().filter(s -> s.type() == Square.Type.STAR).findFirst()
                    .orElseThrow();
            game.testControls().changeSquare(star, Square.Type.REGULAR, null);
            seen.add(tools.counts().get(2));
            ComponentFinder.button(tools, Assets.Texts.get("test.title")).doClick();
            tools.close();
        });
        int questions = Game.Level.MEDIUM.questionSquares();
        int surprises = Game.Level.MEDIUM.surpriseSquares();
        int stars = Game.Level.MEDIUM.protectionSquares();
        assertAll(
                () -> assertEquals(List.of(questions + " of " + questions, surprises + " of " + surprises,
                        stars + " of " + stars, ""), seen.get(0)),
                () -> assertEquals(4 + Game.Level.values().length, seen.get(1), "four tools and three levels"),
                () -> assertEquals(BoardEditorPanel.Tool.QUESTION, seen.get(2)),
                () -> assertEquals((stars - 1) + " of " + stars, seen.get(3)),
                () -> assertEquals(List.of("square QUESTION EASY", "square QUESTION HARD", "square STAR null",
                        "square REGULAR null", "test panel"), heard.said));
    }

    /**
     * The side says that the board is ready with its numbers, shows its share code, and its keys tell the listener
     * with the typed name.
     */
    @Test
    void theSideShowsTheBoardAndItsKeysTellTheListener() throws Exception {
        Assets.Texts.setLanguage(Assets.Texts.Language.ENGLISH);
        Game game = AllScreensTest.testGame(Game.Level.MEDIUM);
        Heard heard = new Heard();
        List<Object> seen = new ArrayList<>();
        List<String> shortCode = new ArrayList<>();
        SwingUtilities.invokeAndWait(() -> {
            BoardEditorPanel.Side side = new BoardEditorPanel.Side(game.state(), heard);
            seen.add(side.statusText());
            seen.add(side.codeText());
            side.setBoardName("Haifa Run");
            for (String key : List.of("editor.save", "editor.play", "editor.export", "editor.importFile",
                    "editor.importCode", "editor.getCode")) {
                ComponentFinder.button(side, Assets.Texts.get(key).toUpperCase()).doClick();
            }
            side.showNote("Saved as Haifa Run.", true);
            seen.add(side.statusText());
            // The short code of the Panther server stands in the box as long as the board stays as it is, and the
            // key beside it turns from GET CODE into COPY.
            side.showShortCode("7K2QXM", BoardDesign.of("x", game.board()).shareCode());
            shortCode.add(side.codeText());
            shortCode.add(ComponentFinder.button(side, Assets.Texts.get("editor.copy").toUpperCase()).getText());
            // The board changes: the note makes room for the numbers again.
            Square star = game.board().sharedTrack().stream().filter(s -> s.type() == Square.Type.STAR).findFirst()
                    .orElseThrow();
            game.testControls().changeSquare(star, Square.Type.REGULAR, null);
            seen.add(side.statusText());
            seen.add(side.codeText());
            side.close();
        });
        BoardDesign design = BoardDesign.of("x", game.board());
        assertAll(
                () -> assertEquals("Ready: " + Game.Level.MEDIUM.questionSquares() + " questions, "
                        + Game.Level.MEDIUM.surpriseSquares() + " surprises, " + Game.Level.MEDIUM.protectionSquares()
                        + " stars", seen.get(0)),
                () -> assertEquals(BoardEditorPanel.Side.NO_CODE, seen.get(1),
                        "no share code before the Panther server gave one"),
                () -> assertEquals("Saved as Haifa Run.", seen.get(2)),
                () -> assertEquals("Ready: " + design.questions() + " questions, " + design.surprises()
                        + " surprises, " + design.stars() + " stars", seen.get(3)),
                () -> assertEquals(List.of("7K2QXM", "COPY"), shortCode, "the short code of the server is shown"),
                () -> assertEquals(BoardEditorPanel.Side.NO_CODE, seen.get(4),
                        "the code belongs to one board: a changed board has no code until the server gives one"),
                () -> assertEquals(List.of("save Haifa Run", "play Haifa Run", "export Haifa Run", "import file",
                        "import code", "code Haifa Run"), heard.said));
    }
}
