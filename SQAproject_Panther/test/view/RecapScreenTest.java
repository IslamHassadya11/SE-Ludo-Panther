package view;

import model.Game;
import model.Piece;
import model.Player;
import org.junit.jupiter.api.Test;

import javax.swing.*;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests of the Game recap screen and its keys on the victory screen: the recap lists the big moments of the match,
 * previous and next step through them, pause holds, a press on a card plays it, and the victory screen offers Game
 * recap after a match with a big moment and Rematch when it is told so.
 */
class RecapScreenTest {

    /**
     * A finished test game of two players in which Islam brought a panther home twice and then won.
     */
    private static Game finished() {
        Game game = AllScreensTest.testGame(Game.Level.MEDIUM);
        for (int i = 0; i < 2; i++) {
            Player player = game.players().get(0);
            Piece piece = player.pieces().get(i);
            game.testControls().giveTurn(player);
            game.testControls().placePiece(piece, piece.lastIndex() - 2);
            game.testControls().setNextRoll(2, 2);
            game.roll();
            game.move(piece);
        }
        game.testControls().giveTurn(game.players().get(0));
        game.testControls().finishNow();
        return game;
    }

    /**
     * The recap shows the moments of the match with their rounds, and its keys step through them.
     */
    @Test
    void theRecapStepsThroughTheBigMoments() throws Exception {
        Assets.Texts.setLanguage(Assets.Texts.Language.ENGLISH);
        Game game = finished();
        List<Object> seen = new ArrayList<>();
        List<String> closed = new ArrayList<>();
        SwingUtilities.invokeAndWait(() -> {
            RecapPanel recap = new RecapPanel();
            recap.setListener(() -> closed.add("closed"));
            recap.showRecap(game.state(), "12", null);
            seen.add(recap.headTexts());
            seen.add(recap.listTexts().size());
            seen.add(recap.listTexts().get(0));
            seen.add(recap.current());
            seen.add(recap.keys().get(0).isEnabled());
            recap.keys().get(2).doClick();
            seen.add(recap.current());
            seen.add(recap.headTexts().get(3));
            recap.keys().get(1).doClick();
            seen.add(recap.isPlaying());
            recap.keys().get(1).doClick();
            seen.add(recap.isPlaying());
            recap.keys().get(2).doClick();
            seen.add(recap.keys().get(2).isEnabled());
            seen.add(recap.listTexts().get(2));
            recap.keys().get(0).doClick();
            seen.add(recap.current());
            recap.play(99);
            seen.add(recap.current());
            recap.stop();
        });
        String name = game.players().get(0).name();
        String winner = game.ranking().get(0).name();
        assertAll(
                () -> assertEquals(3, game.bigMoments().size()),
                () -> assertEquals(List.of("Game 12, Medium, " + game.players().size()
                                + " players. Only the big moments of the game play, one after the other.",
                        "3 big moments", "Round " + game.bigMoments().get(0).round() + " of " + game.round(),
                        "Moment 1 of 3"), seen.get(0)),
                () -> assertEquals(3, seen.get(1)),
                () -> assertEquals("PANTHER HOME! | Round " + game.bigMoments().get(0).round() + " | " + name
                        + " brings a panther home", seen.get(2)),
                () -> assertEquals(0, seen.get(3)),
                () -> assertEquals(false, seen.get(4), "there is nothing before the first moment"),
                () -> assertEquals(1, seen.get(5)),
                () -> assertEquals("Moment 2 of 3", seen.get(6)),
                () -> assertEquals(false, seen.get(7), "Pause holds the recap"),
                () -> assertEquals(true, seen.get(8), "pressed again, it plays on"),
                () -> assertEquals(false, seen.get(9), "there is nothing after the last moment"),
                () -> assertEquals("VICTORY! | Round " + game.round() + " | " + winner + " wins the Panther Ludo game",
                        seen.get(10)),
                () -> assertEquals(1, seen.get(11)),
                () -> assertEquals(2, seen.get(12), "a number past the end plays the last moment"));
    }

    /**
     * The victory screen offers Game recap after a match with a big moment and tells its listener; Rematch shows only
     * when it is offered.
     */
    @Test
    void theVictoryScreenOffersRecapAndRematch() throws Exception {
        Assets.Texts.setLanguage(Assets.Texts.Language.ENGLISH);
        Game game = finished();
        Game plain = AllScreensTest.testGame(Game.Level.EASY);
        plain.quit();
        List<String> told = new ArrayList<>();
        List<Object> seen = new ArrayList<>();
        SwingUtilities.invokeAndWait(() -> {
            GameOverPanel over = new GameOverPanel();
            over.setListener(new GameOverPanel.Listener() {
                @Override
                public void newGameChosen() {
                }

                @Override
                public void menuChosen() {
                }

                @Override
                public void awardsChosen() {
                }

                @Override
                public void recapChosen() {
                    told.add("recap");
                }

                @Override
                public void rematchChosen() {
                    told.add("rematch");
                }
            });
            over.showResult(game.state());
            AbstractButton recap = ComponentFinder.button(over, Assets.Texts.get("over.bar.recap"));
            AbstractButton rematch = ComponentFinder.button(over, Assets.Texts.get("over.bar.rematch"));
            seen.add(recap.isVisible());
            seen.add(rematch.isVisible());
            over.setRematchOffered(true);
            seen.add(rematch.isVisible());
            recap.doClick();
            rematch.doClick();
            over.showResult(plain.state());
            seen.add(recap.isVisible());
        });
        assertAll(
                () -> assertEquals(List.of(true, false, true, false), seen,
                        "Game recap after a match with a big moment, Rematch only when it is offered"),
                () -> assertEquals(List.of("recap", "rematch"), told));
    }
}
