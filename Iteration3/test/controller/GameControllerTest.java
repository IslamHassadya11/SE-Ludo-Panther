package controller;

import model.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import view.GamePanel;

import javax.swing.SwingUtilities;
import java.time.Clock;
import java.util.List;
import java.util.SplittableRandom;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests of the game controller, on the Swing event thread like in the program: it shows a match, passes Roll to the
 * model, shows the test panel next to a test game only, and stops cleanly.
 */
class GameControllerTest {

    private static final List<Player.Setup> PLAYERS = List.of(new Player.Setup("Islam", Player.Color.PRESETS.get(0)),
            new Player.Setup("Rami", Player.Color.PRESETS.get(2)));

    @BeforeAll
    static void data() {
        ControllerTestData.prepare();
    }

    @AfterEach
    void stop() {
        onScreen(() -> {
            GameController.instance().stop();
            return null;
        });
    }

    /**
     * Runs a step on the Swing event thread and returns its result.
     */
    private static <T> T onScreen(Supplier<T> step) {
        AtomicReference<T> result = new AtomicReference<>();
        try {
            SwingUtilities.invokeAndWait(() -> result.set(step.get()));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
        return result.get();
    }

    /**
     * An Easy game that always rolls a 3 (no panther can leave its castle).
     */
    private static Game normalGame() {
        return new Game(Game.Level.EASY, Board.build(Game.Level.EASY, new SplittableRandom(1)), PLAYERS,
                () -> Dice.Roll.stepOnly(3), new SplittableRandom(2), Clock.systemUTC());
    }

    /**
     * A Medium test game.
     */
    private static Game testGame() {
        SplittableRandom rng = new SplittableRandom(5);
        return Game.testGame(Game.Level.MEDIUM, Board.build(Game.Level.MEDIUM, rng), PLAYERS,
                () -> new Dice.Roll(3, 2), () -> new Dice.Roll(3, 2),
                QuestionBank.instance().newDeck(rng), () -> Surprise.BACK_THREE, () -> 0L,
                Clock.systemUTC());
    }

    /**
     * A started match runs on the game screen with its ID, without a test panel; after stop nothing runs.
     */
    @Test
    void startAndStopAMatch() {
        Game game = normalGame();
        GamePanel screen = onScreen(GamePanel::new);
        onScreen(() -> {
            GameController.instance().start(game, 42, screen, false);
            return null;
        });
        assertTrue(onScreen(() -> GameController.instance().isRunning()));
        assertSame(game, onScreen(() -> GameController.instance().currentGame()));
        assertEquals(42, (int) onScreen(() -> GameController.instance().gameId()));
        assertNull(onScreen(() -> TestModeController.instance().panel()), "no test panel in a normal game");
        onScreen(() -> {
            GameController.instance().stop();
            return null;
        });
        assertFalse(onScreen(() -> GameController.instance().isRunning()));
        assertNull(onScreen(() -> GameController.instance().currentGame()));
    }

    /**
     * Roll is passed to the model: the game no longer waits for that roll.
     */
    @Test
    void rollIsPassedToTheGame() {
        Game game = normalGame();
        GamePanel screen = onScreen(GamePanel::new);
        onScreen(() -> {
            GameController.instance().start(game, 1, screen, true);
            GameController.instance().rollRequested();
            return null;
        });
        assertTrue(game.lastRoll().isPresent(), "the dice were rolled");
        assertNotEquals(Game.Phase.AWAITING_ROLL, game.phase(), "a 3 cannot release a panther: a notice is shown");
    }

    /**
     * A test game gets the test panel on its game screen; it goes away when the match stops.
     */
    @Test
    void testGameGetsTheTestPanel() {
        Game game = testGame();
        GamePanel screen = onScreen(GamePanel::new);
        onScreen(() -> {
            GameController.instance().start(game, 2, screen, false);
            return null;
        });
        assertNotNull(onScreen(() -> TestModeController.instance().panel()));
        onScreen(() -> {
            GameController.instance().stop();
            return null;
        });
        assertNull(onScreen(() -> TestModeController.instance().panel()));
    }

    /**
     * A running match moves to a rebuilt game screen (after the language or look changed) and goes on there.
     */
    @Test
    void matchMovesToARebuiltScreen() {
        Game game = testGame();
        GamePanel first = onScreen(GamePanel::new);
        GamePanel rebuilt = onScreen(GamePanel::new);
        onScreen(() -> {
            GameController.instance().start(game, 3, first, true);
            GameController.instance().setPaused(true);
            GameController.instance().moveToPanel(rebuilt);
            GameController.instance().setPaused(false);
            return null;
        });
        assertSame(game, onScreen(() -> GameController.instance().currentGame()));
        assertNotNull(onScreen(() -> TestModeController.instance().panel()), "the test panel moves along");
    }
}
