package controller;

import model.DailyChallenge;
import model.Game;
import model.Piece;
import model.Player;
import model.PlayerAccounts;
import model.QuestionBank;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import view.Assets;
import view.DailyChallengePanel;
import view.GamePanel;
import view.PlayerLoginPanel;

import javax.swing.SwingUtilities;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests of the daily challenge from its screen to its end: a guest plays it, the best try is kept and walks as the
 * ghost on the next try, rolls that run out end the try, and a logged-in player gets the coins of the server and
 * stands in the list of the day.
 */
class DailyChallengeControllerTest {

    @TempDir
    Path folder;

    private RoomServerController server;
    private final List<String> heard = new ArrayList<>();
    private GamePanel gamePanel;

    @AfterEach
    void stopServer() {
        if (server != null) {
            server.stop();
        }
    }

    private DailyChallengeController controller(DailyChallengePanel panel, PlayerAccountController account,
                                                Clock clock) {
        return new DailyChallengeController(new DailyChallengeController.Host() {
            @Override
            public GamePanel play(Game game) {
                heard.add("play");
                gamePanel = new GamePanel();
                gamePanel.bind(game.state(), 1);
                gamePanel.setChallenge(true);
                return gamePanel;
            }

            @Override
            public void showChallengeScreen() {
                heard.add("screen");
            }

            @Override
            public void showMenu() {
                heard.add("menu");
            }
        }, panel, account, folder.resolve("data"), QuestionBank::startingQuestions, clock);
    }

    private static void onScreen(Runnable work) throws Exception {
        SwingUtilities.invokeAndWait(work);
    }

    private static void waitFor(BooleanSupplier done) throws Exception {
        long end = System.currentTimeMillis() + 20_000;
        while (System.currentTimeMillis() < end) {
            AtomicReference<Boolean> now = new AtomicReference<>(false);
            SwingUtilities.invokeAndWait(() -> now.set(done.getAsBoolean()));
            if (now.get()) {
                return;
            }
            Thread.sleep(20);
        }
        fail("the server did not answer in time");
    }

    /** Plays the game until the player rolled once and the game waits for a roll again. */
    private static void firstTurn(Game game, DailyChallenge.Run run) {
        for (int i = 0; i < 300 && !(run.rolls() >= 1 && game.phase() == Game.Phase.AWAITING_ROLL); i++) {
            step(game, true);
        }
    }

    private static void step(Game game, boolean well) {
        switch (game.phase()) {
            case AWAITING_ROLL -> game.roll();
            case AWAITING_MOVE -> game.move(well
                    ? game.movablePieces().stream().max(Comparator.comparingInt(Piece::progress)).orElseThrow()
                    : game.movablePieces().stream().min(Comparator.comparingInt(Piece::progress)).orElseThrow());
            case AWAITING_ANSWER -> {
                int right = game.question().orElseThrow().correctIndex();
                game.answer(well ? right : (right + 1) % 4);
            }
            case SHOWING_ANSWER -> game.continueAfterAnswer();
            case SHOWING_SURPRISE -> game.acknowledgeSurprise();
            case CHOOSING_VICTIM -> game.chooseVictim(game.victimChoices().iterator().next());
            case SHOWING_NOTICE -> game.acknowledgeNotice();
            default -> {
            }
        }
    }

    /**
     * A guest opens the screen, plays, and brings two panthers home: the try is kept as the best of the day and the
     * screen says so. On the next try the ghost floats on the board and the top bar names it. A try whose rolls run
     * out ends by itself and the screen says so, and the best try stays.
     */
    @Test
    void aGuestPlaysAndTheBestTryWalksAsTheGhost() throws Exception {
        Assets.Texts.setLanguage(Assets.Texts.Language.ENGLISH);
        Clock clock = Clock.fixed(Instant.parse("2026-12-27T10:00:00Z"), ZoneOffset.UTC);
        LocalDate day = LocalDate.of(2026, 12, 27);
        AtomicReference<DailyChallengePanel> panel = new AtomicReference<>();
        AtomicReference<DailyChallengeController> made = new AtomicReference<>();
        onScreen(() -> {
            panel.set(new DailyChallengePanel());
            made.set(controller(panel.get(), new PlayerAccountController(() -> "http://127.0.0.1:9"), clock));
            made.get().open();
        });
        DailyChallengeController challenge = made.get();
        List<String> atOpen = panel.get().shownWords();

        // The first try: no ghost yet; after the first turn both panthers of the task are put at home.
        AtomicReference<Game> first = new AtomicReference<>();
        List<Object> seen = new ArrayList<>();
        onScreen(() -> {
            challenge.challengePlayRequested();
            DailyChallenge.Run run = challenge.run().orElseThrow();
            Game game = challenge.game();
            first.set(game);
            seen.add(gamePanel.boardPanel().ghostSquare() == null);
            seen.add(gamePanel.topNote());
            firstTurn(game, run);
            Player player = run.player();
            game.testControls().placeHome(player.pieces().get(0));
            game.testControls().placeHome(player.pieces().get(1));
            challenge.endIfOver();
            seen.add(game.isOver());
            seen.add(run.counted());
            challenge.finished(game);
        });
        String doneLine = panel.get().resultText();
        List<String> afterDone = panel.get().shownWords();
        int kept = new DailyChallenge.Store(folder.resolve("data")).best(day).orElseThrow().rolls();

        // The second try: the ghost of the first try floats on the board; this try uses up its rolls.
        List<Object> second = new ArrayList<>();
        onScreen(() -> {
            challenge.challengePlayRequested();
            DailyChallenge.Run run = challenge.run().orElseThrow();
            Game game = challenge.game();
            second.add(gamePanel.boardPanel().ghostSquare() != null);
            second.add(gamePanel.topNote());
            for (int i = 0; i < 3000 && !game.isOver(); i++) {
                if (run.isOver() && game.phase() == Game.Phase.AWAITING_ROLL) {
                    challenge.endIfOver();
                } else {
                    step(game, false);
                }
            }
            second.add(game.isOver());
            second.add(run.isDone());
            second.add(run.counted());
            challenge.finished(game);
            second.add(challenge.isChallenge(game));
            second.add(gamePanel.boardPanel().ghostSquare() == null);
        });
        String secondLine = panel.get().resultText();
        int keptAfter = new DailyChallenge.Store(folder.resolve("data")).best(day).orElseThrow().rolls();
        onScreen(challenge::challengeClosed);
        assertAll(
                () -> assertTrue(atOpen.contains("NO GHOST YET"), atOpen.toString()),
                () -> assertTrue(atOpen.contains("Log in to be on this list and to get the coins.")),
                () -> assertEquals(true, seen.get(0), "no ghost on the first try"),
                () -> assertEquals("Daily challenge: roll 1 of 12", seen.get(1)),
                () -> assertEquals(true, seen.get(2), "two panthers at home end the game"),
                () -> assertTrue(doneLine.startsWith("Challenge done! Two panthers are home after " + seen.get(3)
                        + " rolls."), doneLine),
                () -> assertTrue(doneLine.contains("your ghost now"), doneLine),
                () -> assertTrue(afterDone.contains(seen.get(3) + " ROLLS"), afterDone.toString()),
                () -> assertEquals(seen.get(3), kept),
                () -> assertEquals(true, second.get(0), "the ghost floats on the board"),
                () -> assertEquals("Ghost: your best: " + kept + " rolls. You: roll 1", second.get(1)),
                () -> assertEquals(true, second.get(2), "the try ends by itself"),
                () -> assertTrue((boolean) second.get(3) || (int) second.get(4) >= DailyChallenge.ROLL_LIMIT),
                () -> assertTrue((boolean) second.get(3) ? secondLine.startsWith("Challenge done!")
                        : secondLine.startsWith("Not this time"), secondLine),
                () -> assertEquals(false, second.get(5), "the game left the challenge"),
                () -> assertEquals(true, second.get(6), "the ghost left the board"),
                () -> assertTrue(keptAfter <= kept, "the best try is never replaced by a worse one"),
                () -> assertEquals(List.of("screen", "play", "screen", "play", "screen", "menu"), heard));
    }

    /**
     * A logged-in player who finishes the challenge gets the coins of the server once and stands in the list of the
     * day; the second finished try of the day gives no coins.
     */
    @Test
    void aLoggedInPlayerGetsTheCoinsAndIsListed() throws Exception {
        Assets.Texts.setLanguage(Assets.Texts.Language.ENGLISH);
        server = new RoomServerController("127.0.0.1", 0,
                new PlayerAccounts(folder.resolve("server"), 1000, new SecureRandom(), Clock.systemUTC()));
        String address = "http://127.0.0.1:" + server.port();
        PlayerAccountController account = new PlayerAccountController(() -> address);
        AtomicInteger in = new AtomicInteger();
        AtomicReference<DailyChallengePanel> panel = new AtomicReference<>();
        AtomicReference<DailyChallengeController> made = new AtomicReference<>();
        onScreen(() -> {
            account.setScreen(new PlayerLoginPanel());
            account.openLogin(in::incrementAndGet, () -> { });
            account.playerRegisterRequested("Dana", "long enough for all".toCharArray());
        });
        waitFor(() -> in.get() == 1);
        int coinsBefore = account.profile().orElseThrow().coins();
        onScreen(() -> {
            panel.set(new DailyChallengePanel());
            made.set(controller(panel.get(), account, Clock.systemUTC()));
            made.get().open();
        });
        DailyChallengeController challenge = made.get();
        AtomicInteger rolls = new AtomicInteger();
        Runnable finishATry = () -> {
            challenge.challengePlayRequested();
            DailyChallenge.Run run = challenge.run().orElseThrow();
            Game game = challenge.game();
            firstTurn(game, run);
            game.testControls().placeHome(run.player().pieces().get(0));
            game.testControls().placeHome(run.player().pieces().get(1));
            challenge.endIfOver();
            rolls.set(run.counted());
            challenge.finished(game);
        };
        onScreen(finishATry);
        waitFor(() -> panel.get().resultText().contains("+25 coins"));
        waitFor(() -> panel.get().shownWords().contains("Dana " + rolls.get()));
        waitFor(() -> account.profile().orElseThrow().coins() == coinsBefore + DailyChallenge.COINS);
        String name = challenge.run().isPresent() ? "" : account.profile().orElseThrow().name();
        onScreen(finishATry);
        Thread.sleep(800);
        waitFor(() -> true);
        String again = panel.get().resultText();
        int coinsAfter = account.profile().orElseThrow().coins();
        assertAll(
                () -> assertEquals("Dana", name),
                () -> assertFalse(again.contains("coins"), again),
                () -> assertEquals(coinsBefore + DailyChallenge.COINS, coinsAfter, "the coins come once a day"));
    }
}
