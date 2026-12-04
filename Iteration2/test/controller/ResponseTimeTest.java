package controller;

import model.Board;
import model.Dice;
import model.Game;
import model.GameHistory;
import model.Piece;
import model.Player;
import model.Question;
import model.Square;
import model.Surprise;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import view.GamePanel;
import view.HistoryPanel;

import javax.swing.JComponent;
import javax.swing.SwingUtilities;
import java.awt.Component;
import java.awt.Container;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.SplittableRandom;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Response times (NFR-10–13, NFR-15–17), measured on the real game screen, history screen and history file. The
 * screens are laid out and drawn at 1280 × 720 in memory, without opening a window; the dice and the moves run their
 * real animations on the Swing timers. The SRS limits hold for the weakest computer that runs Windows 11, so every
 * test also prints the measured time, to show how much room is left. NFR-09 and NFR-14 need real windows: the screen
 * test checks them.
 */
class ResponseTimeTest {

    private static final List<Player.Setup> PLAYERS = List.of(
            new Player.Setup("Islam", Player.Color.PRESETS.get(0)),
            new Player.Setup("Fahid", Player.Color.PRESETS.get(1)),
            new Player.Setup("Rami", Player.Color.PRESETS.get(2)),
            new Player.Setup("Ghazal", Player.Color.PRESETS.get(3)));

    /** Squares of the longest move that the test plays: 5 × (6 − 1) on Hard. */
    private static final int LONG_MOVE = 25;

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
     * After Start, the Hard board is built, the game is set up and its screen is laid out and drawn within 1 second
     * (NFR-11).
     */
    @Test
    void gameScreenIsReadyWithinOneSecondOfStart() {
        long start = System.nanoTime();
        onScreen(() -> {
            SplittableRandom rng = new SplittableRandom(11);
            Game game = new Game(Game.Level.HARD, Board.build(Game.Level.HARD, rng), PLAYERS,
                    Dice.forLevel(Game.Level.HARD, rng), new Dice.Boosted(rng, Dice.ULTRA_BOOST_FACES),
                    NO_QUESTIONS, () -> Surprise.LOSE_NEXT_TURN, rng, Clock.systemUTC());
            GamePanel screen = new GamePanel();
            GameController.instance().start(game, 1, screen, true);
            draw(screen);
            return null;
        });
        assertWithin(1000, start, "NFR-11: game screen after Start");
    }

    /**
     * After Roll, the dice finish their animation and show the result within 1 second, and the click itself takes the
     * event thread less than 0.1 seconds, so the screen reacts at once (NFR-10, NFR-12).
     */
    @Test
    void diceResultAppearsWithinOneSecondOfRoll() {
        Match match = match(new Dice.Roll(3, 2));
        long start = System.nanoTime();
        long click = timeOnScreen(() -> GameController.instance().rollRequested());
        waitUntil(() -> onScreen(() -> !match.screen.isBusy()));
        assertWithin(1000, start, "NFR-12: dice result after Roll");
        assertTrue(click < 100, "NFR-10: the click took " + click + " ms on the event thread");
        System.out.println("NFR-10: Roll click on the event thread: " + click + " ms");
    }

    /**
     * The longest move of the test, 25 squares on Hard, is shown square by square and has landed within 1 second, and
     * the click on the panther takes the event thread less than 0.1 seconds (NFR-10, NFR-13).
     */
    @Test
    void longMoveTakesAtMostOneSecond() {
        Match match = match(new Dice.Roll(6, 1), new Dice.Roll(5, 6));
        Piece piece = match.game.currentPlayer().pieces().get(0);
        roll();
        onScreen(() -> {
            GameController.instance().pieceClicked(piece);
            return null;
        });
        waitUntil(() -> onScreen(() -> !match.screen.isBusy() && match.game.phase() == Game.Phase.AWAITING_ROLL));
        roll();
        long start = System.nanoTime();
        long click = timeOnScreen(() -> GameController.instance().pieceClicked(piece));
        waitUntil(() -> onScreen(() -> !match.screen.isBusy()));
        assertEquals(LONG_MOVE, piece.progress(), "the panther moved 25 squares");
        assertWithin(1000, start, "NFR-13: a move of 25 squares");
        assertTrue(click < 100, "NFR-10: the click took " + click + " ms on the event thread");
    }

    /**
     * With 1,000 games in the history file, saving one more takes at most 1 second, and every game is kept
     * (NFR-15, NFR-16).
     */
    @Test
    void savingAGameTakesAtMostOneSecond(@TempDir Path folder) {
        GameHistory history = new GameHistory(folder);
        fill(history, 1000);
        long start = System.nanoTime();
        history.append(record(1001));
        assertWithin(1000, start, "NFR-16: saving a game with 1,000 in the file");
        assertEquals(1001, history.readAll().games().size(), "NFR-15: every saved game is kept");
    }

    /**
     * With 1,000 games in the history file, the history screen reads them and is laid out and drawn within 1 second
     * (NFR-17).
     */
    @Test
    void historyScreenOpensWithinOneSecond(@TempDir Path folder) {
        GameHistory history = new GameHistory(folder);
        fill(history, 1000);
        long start = System.nanoTime();
        int shown = onScreen(() -> {
            HistoryPanel screen = new HistoryPanel();
            GameHistory.ReadResult games = history.readAll();
            screen.showRecords(games);
            draw(screen);
            return games.games().size();
        });
        assertWithin(1000, start, "NFR-17: history screen with 1,000 games");
        assertEquals(1000, shown);
    }

    // ------------------------------------------------------------------ helpers

    /** The panthers of these tests never stop on a question square, so no question is asked. */
    private static final Question.Source NO_QUESTIONS = level -> {
        throw new IllegalStateException("no question is expected");
    };

    /**
     * A started match and its game screen.
     *
     * @param game   the match
     * @param screen its game screen
     */
    private record Match(Game game, GamePanel screen) {
    }

    /**
     * Starts a Hard match of four players with these rolls, on its own game screen. The board is the first (by seed) on
     * which the first player's 25th square has no effect, so the long move ends without a window.
     */
    private static Match match(Dice.Roll... rolls) {
        for (long seed = 0; ; seed++) {
            SplittableRandom rng = new SplittableRandom(seed);
            Deque<Dice.Roll> scripted = new ArrayDeque<>(List.of(rolls));
            Game game = new Game(Game.Level.HARD, Board.build(Game.Level.HARD, rng), PLAYERS, scripted::remove,
                    new Dice.Boosted(rng, Dice.ULTRA_BOOST_FACES), NO_QUESTIONS, () -> Surprise.LOSE_NEXT_TURN, rng,
                    Clock.systemUTC());
            Square.Type type = game.currentPlayer().pieces().get(0).path().get(LONG_MOVE).type();
            if (type != Square.Type.QUESTION && type != Square.Type.SURPRISE) {
                GamePanel screen = onScreen(GamePanel::new);
                onScreen(() -> {
                    GameController.instance().start(game, 1, screen, false);
                    draw(screen);
                    return null;
                });
                return new Match(game, screen);
            }
        }
    }

    /**
     * Rolls and waits until the dice have stopped.
     */
    private static void roll() {
        onScreen(() -> {
            GameController.instance().rollRequested();
            return null;
        });
        waitUntil(() -> onScreen(() -> GameController.instance().currentGame().phase() != Game.Phase.AWAITING_ROLL
                && !GameController.instance().currentGame().legalMoves().isEmpty()));
        sleep(500);
    }

    /**
     * Saves games 1 to {@code games} in the history file.
     */
    private static void fill(GameHistory history, int games) {
        for (int id = 1; id <= games; id++) {
            history.append(record(id));
        }
    }

    /**
     * @return a saved game of three players with this ID
     */
    private static GameHistory.GameRecord record(int id) {
        return new GameHistory.GameRecord(id, Game.Level.MEDIUM, LocalDateTime.of(2026, 11, 1, 10, 0).plusHours(id),
                List.of("Dana", "Omer", "Lior"), Duration.ofMinutes(12).plusSeconds(id % 60));
    }

    /**
     * Lays the screen out at 1280 × 720 and draws it into an image, as a window would.
     */
    private static void draw(JComponent screen) {
        screen.setSize(1280, 720);
        layOut(screen);
        BufferedImage image = new BufferedImage(1280, 720, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = image.createGraphics();
        screen.paint(g);
        g.dispose();
    }

    /**
     * Lays out the component and everything inside it.
     */
    private static void layOut(Component c) {
        c.doLayout();
        if (c instanceof Container container) {
            for (Component child : container.getComponents()) {
                layOut(child);
            }
        }
    }

    /**
     * Fails if more than {@code limitMillis} passed since {@code startNanos}, and prints the measured time.
     */
    private static void assertWithin(long limitMillis, long startNanos, String what) {
        long millis = (System.nanoTime() - startNanos) / 1_000_000;
        System.out.println(what + ": " + millis + " ms (limit " + limitMillis + " ms)");
        assertTrue(millis <= limitMillis, what + " took " + millis + " ms, more than " + limitMillis + " ms");
    }

    /**
     * Runs a step on the event thread and returns how long it kept the event thread busy, in milliseconds.
     */
    private static long timeOnScreen(Runnable step) {
        return onScreen(() -> {
            long start = System.nanoTime();
            step.run();
            return (System.nanoTime() - start) / 1_000_000;
        });
    }

    /**
     * Waits up to 5 seconds for the condition, checking every 2 ms.
     */
    private static void waitUntil(BooleanSupplier condition) {
        long end = System.nanoTime() + 5_000_000_000L;
        while (!condition.getAsBoolean()) {
            assertTrue(System.nanoTime() < end, "the screen did not get there within 5 seconds");
            sleep(2);
        }
    }

    /**
     * Waits for this many milliseconds.
     */
    private static void sleep(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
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
}
