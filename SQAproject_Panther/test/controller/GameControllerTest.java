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

    /**
     * A match in which Robot 2 is a computer opponent; the first player of the turn order begins.
     *
     * @param robotBegins {@code true} if the robot begins
     */
    private static Game gameAgainstAComputer(boolean robotBegins) {
        Player.Setup person = new Player.Setup("Islam", Player.Color.PRESETS.get(0));
        Player.Setup robot = new Player.Setup("Robot 2", Player.Color.PRESETS.get(2), ComputerPlayer.Skill.HARD);
        return new Game(Game.Level.EASY, Board.build(Game.Level.EASY, new SplittableRandom(1)),
                robotBegins ? List.of(robot, person) : List.of(person, robot), () -> Dice.Roll.stepOnly(3), () -> 0L,
                Clock.systemUTC());
    }

    /**
     * A computer opponent that begins rolls by itself, also with the turn timer off; pressing Roll Dice for it does
     * nothing.
     */
    @Test
    void aComputerOpponentPlaysByItself() throws Exception {
        Game game = gameAgainstAComputer(true);
        GamePanel screen = onScreen(GamePanel::new);
        onScreen(() -> {
            GameController.instance().start(game, 4, screen, false);
            GameController.instance().rollRequested();
            return null;
        });
        assertTrue(game.currentPlayer().isComputer());
        assertTrue(game.lastRoll().isEmpty(), "nobody can roll for the computer");
        for (int i = 0; i < 100 && onScreen(() -> game.lastRoll().isEmpty()); i++) {
            Thread.sleep(50);
        }
        assertTrue(onScreen(() -> game.lastRoll().isPresent()), "the computer rolled by itself");
    }

    /**
     * A computer opponent that begins also rolls when the match starts with its opening (the scratches and the cards
     * of the players): it waits until the opening is over and then plays.
     */
    @Test
    void aComputerThatBeginsRollsAfterTheOpening() throws Exception {
        Game game = gameAgainstAComputer(true);
        GamePanel screen = onScreen(GamePanel::new);
        onScreen(() -> {
            GameController.instance().start(game, 6, screen, false);
            screen.playIntro();
            return null;
        });
        for (int i = 0; i < 300 && onScreen(() -> game.lastRoll().isEmpty()); i++) {
            Thread.sleep(50);
        }
        assertTrue(onScreen(() -> game.lastRoll().isPresent()), "the computer rolled after the opening");
    }

    /**
     * Only the answers of people are counted for the statistics: not those of a computer opponent and not those of a test
     * game.
     */
    @Test
    void onlyAnswersOfPeopleAreCounted() {
        Question question = QuestionBank.instance().questions().get(0);
        Supplier<Integer> counted = () -> AdminController.instance().questionStats().results(List.of(question)).get(0)
                .answered();
        int before = counted.get();
        for (Game game : List.of(gameAgainstAComputer(true), testGame(), gameAgainstAComputer(false))) {
            GamePanel screen = onScreen(GamePanel::new);
            onScreen(() -> {
                GameController.instance().start(game, 5, screen, false);
                GameController.instance().questionAnswered(new Game.Answer(game.currentPlayer(), question, 1, false));
                GameController.instance().stop();
                return null;
            });
        }
        assertEquals(before + 1, counted.get(), "only the person in the last match");
    }

    /**
     * Stand-in: without the setting nobody can leave to the computer. With it, the person whose turn it is leaves
     * and the computer plays on for that player by itself, also on later turns; the setting stays when the screen
     * is rebuilt; Roll Dice brings the player back; and a new match starts without it.
     */
    @Test
    void standInLetsTheComputerPlayOnForAPlayerWhoLeft() throws Exception {
        Game game = normalGame();
        GamePanel screen = onScreen(GamePanel::new);
        GameController games = GameController.instance();
        boolean offByDefault = onScreen(() -> {
            games.start(game, 7, screen, false);
            return games.standInCandidate().isEmpty();
        });
        Player first = game.playerToAct();
        String candidate = onScreen(() -> {
            games.offerStandIn(true);
            return games.standInCandidate().map(Player::name).orElse("");
        });
        onScreen(() -> {
            games.standInForCurrentPlayer();
            return null;
        });
        boolean standsIn = onScreen(() -> games.isStandIn(first) && games.computerActs());
        boolean nobodyElseLeaves = onScreen(() -> games.standInCandidate().isEmpty());
        // The computer rolls for the player who left; the other player then plays themselves.
        long end = System.currentTimeMillis() + 20_000;
        while (onScreen(game::playerToAct) == first && System.currentTimeMillis() < end) {
            Thread.sleep(50);
        }
        Player second = onScreen(game::playerToAct);
        boolean otherPlaysThemselves = onScreen(() -> !games.computerActs());
        GamePanel rebuilt = onScreen(GamePanel::new);
        boolean keptOnRebuiltScreen = onScreen(() -> {
            games.moveToPanel(rebuilt);
            return games.isStandIn(first) && games.standInCandidate().isPresent();
        });
        // The other player rolls (a 3: nothing can move), and the turn is the stand-in's again.
        end = System.currentTimeMillis() + 20_000;
        onScreen(() -> {
            games.rollRequested();
            return null;
        });
        while (onScreen(game::playerToAct) != first && System.currentTimeMillis() < end) {
            Thread.sleep(50);
        }
        boolean computerAgain = onScreen(() -> game.playerToAct() == first && games.computerActs());
        boolean back = onScreen(() -> {
            games.rollRequested();
            return !games.isStandIn(first) && !games.computerActs();
        });
        boolean nextMatchWithout = onScreen(() -> {
            games.start(normalGame(), 8, rebuilt, false);
            return games.standInCandidate().isEmpty();
        });
        assertAll(
                () -> assertTrue(offByDefault, "without the setting the Leave window has no fourth key"),
                () -> assertEquals(first.name(), candidate),
                () -> assertTrue(standsIn),
                () -> assertTrue(nobodyElseLeaves, "the computer plays already: nobody is asked"),
                () -> assertNotSame(first, second, "the computer played the turn of the player who left"),
                () -> assertTrue(otherPlaysThemselves),
                () -> assertTrue(keptOnRebuiltScreen),
                () -> assertTrue(computerAgain, "the computer also plays the next turn of that player"),
                () -> assertTrue(back, "Roll Dice brings the player back"),
                () -> assertTrue(nextMatchWithout));
    }
}
