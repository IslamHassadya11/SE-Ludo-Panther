package model;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests of the daily challenge: the game of a day is the same for everybody and different on another day, a try
 * counts the rolls and the rolls that right answers save, the task is two panthers home, and the best try of a day
 * is kept with its ghost and the days in a row.
 */
class DailyChallengeTest {

    @TempDir
    Path folder;

    private static final LocalDate DAY = LocalDate.of(2026, 12, 27);

    private static Game game(LocalDate day) {
        return DailyChallenge.build(day, new Player.Setup("Dana", Player.Color.PRESETS.get(0)),
                new Player.Setup("Rival", Player.Color.PRESETS.get(2), ComputerPlayer.Skill.MEDIUM),
                QuestionBank.startingQuestions());
    }

    private static List<Integer> places(Game game) {
        List<Integer> places = new ArrayList<>();
        for (Player player : game.players()) {
            for (Piece piece : player.pieces()) {
                places.add(piece.isOnBoard() ? piece.progress() : -1);
            }
        }
        return places;
    }

    /** Plays a game with the same simple choices: the furthest panther moves, every answer is right. */
    private static List<String> play(Game game, DailyChallenge.Run run, int mostSteps) {
        List<String> rolls = new ArrayList<>();
        for (int i = 0; i < mostSteps && !game.isOver() && !run.isOver(); i++) {
            switch (game.phase()) {
                case AWAITING_ROLL -> rolls.add(game.roll().toString());
                case AWAITING_MOVE -> game.move(game.movablePieces().stream()
                        .max(java.util.Comparator.comparingInt(Piece::progress)).orElseThrow());
                case AWAITING_ANSWER -> game.answer(game.question().orElseThrow().correctIndex());
                case SHOWING_ANSWER -> game.continueAfterAnswer();
                case SHOWING_SURPRISE -> game.acknowledgeSurprise();
                case CHOOSING_VICTIM -> game.chooseVictim(game.victimChoices().iterator().next());
                case SHOWING_NOTICE -> game.acknowledgeNotice();
                default -> {
                }
            }
        }
        return rolls;
    }

    /**
     * The game of a day starts the same for everybody: the same places, the player on turn with two panthers far
     * along the way and none at home; the same choices give the same rolls; another day is another game.
     */
    @Test
    void theSameGameForEverybodyThatDay() {
        Game first = game(DAY);
        Game second = game(DAY);
        Game tomorrow = game(DAY.plusDays(1));
        List<Integer> start = places(first);
        Player player = first.players().get(0);
        long onTheWay = player.pieces().stream().filter(Piece::isOnBoard).count();
        int nearest = player.pieces().get(0).lastIndex() - player.pieces().get(0).progress();
        int homeAtStart = player.finishedCount();
        boolean playerStarts = first.currentPlayer() == player;
        List<String> rollsFirst = play(first, new DailyChallenge.Run(first), 400);
        List<String> rollsSecond = play(second, new DailyChallenge.Run(second), 400);
        assertAll(
                () -> assertEquals(start, places(game(DAY))),
                () -> assertNotEquals(start, places(tomorrow)),
                () -> assertTrue(playerStarts, "the player starts"),
                () -> assertEquals(2, onTheWay),
                () -> assertEquals(0, homeAtStart),
                () -> assertTrue(nearest >= 14 && nearest <= 22, "the first panther is close to home: " + nearest),
                () -> assertTrue(first.isTestGame(), "the challenge is never saved to the game history"),
                () -> assertEquals(Game.Level.MEDIUM, first.level()),
                () -> assertFalse(rollsFirst.isEmpty()),
                () -> assertEquals(rollsFirst, rollsSecond, "the same choices give the same rolls"),
                () -> assertEquals(Game.Level.EASY, DailyChallenge.levelFor(List.of())));
    }

    /**
     * A try counts the rolls of the player only, a right answer saves one, the trail has one place for every roll,
     * and the try is over when two panthers are home or the rolls are used up.
     */
    @Test
    void aTryCountsRollsAndEnds() {
        Game game = game(DAY);
        DailyChallenge.Run run = new DailyChallenge.Run(game);
        Player player = run.player();
        boolean overAtStart = run.isOver();
        play(game, run, 2000);
        int rolls = run.rolls();
        int right = game.stats().questionsRight(player);
        assertAll(
                () -> assertFalse(overAtStart),
                () -> assertTrue(run.isOver()),
                () -> assertEquals(Math.max(0, rolls - right), run.counted()),
                () -> assertEquals(rolls, run.trail().size()),
                () -> assertEquals(player.finishedCount(), run.home()),
                () -> assertTrue(run.isDone() ? run.home() >= DailyChallenge.PANTHERS
                        : run.counted() >= DailyChallenge.ROLL_LIMIT),
                () -> assertTrue(rolls >= 1 && rolls <= 200));
    }

    /**
     * Only a try whose task was done is kept, and only if it is better than the best one; the ghost stands where the
     * leading panther stood after each roll; the days in a row and the week come from the kept days.
     */
    @Test
    void theBestTryIsKeptWithItsGhost() {
        DailyChallenge.Store store = new DailyChallenge.Store(folder);
        Game game = game(DAY);
        DailyChallenge.Run open = new DailyChallenge.Run(game);
        boolean keptOpen = store.keep(DAY, open);
        // A try that is done: after the first turn of the player both panthers of the task are put at home.
        for (int i = 0; i < 200 && !(open.rolls() >= 1 && game.phase() == Game.Phase.AWAITING_ROLL); i++) {
            switch (game.phase()) {
                case AWAITING_ROLL -> game.roll();
                case AWAITING_MOVE -> game.move(game.movablePieces().iterator().next());
                case AWAITING_ANSWER -> game.answer(game.question().orElseThrow().correctIndex());
                case SHOWING_ANSWER -> game.continueAfterAnswer();
                case SHOWING_SURPRISE -> game.acknowledgeSurprise();
                case CHOOSING_VICTIM -> game.chooseVictim(game.victimChoices().iterator().next());
                case SHOWING_NOTICE -> game.acknowledgeNotice();
                default -> {
                }
            }
        }
        Player player = open.player();
        game.testControls().placeHome(player.pieces().get(0));
        game.testControls().placeHome(player.pieces().get(1));
        boolean kept = store.keep(DAY, open);
        boolean again = store.keep(DAY, open);
        Optional<DailyChallenge.Best> best = store.best(DAY);
        store.keep(DAY.minusDays(1), open);
        store.keep(DAY.minusDays(3), open);
        DailyChallenge.Store reopened = new DailyChallenge.Store(folder);
        assertAll(
                () -> assertFalse(keptOpen, "a try that is not done is not kept"),
                () -> assertTrue(kept),
                () -> assertFalse(again, "the same result is not better"),
                () -> assertEquals(open.counted(), best.orElseThrow().rolls()),
                () -> assertEquals(open.trail(), best.orElseThrow().trail()),
                () -> assertEquals(open.trail().get(0), best.orElseThrow().ghostAt(1)),
                () -> assertEquals(-1, best.orElseThrow().ghostAt(0)),
                () -> assertEquals(-1, best.orElseThrow().ghostAt(99)),
                () -> assertEquals(2, reopened.streak(DAY), "today and yesterday"),
                () -> assertEquals(2, reopened.streak(DAY.plusDays(1)), "today is still open: the row ends yesterday"),
                () -> assertEquals(0, reopened.streak(DAY.plusDays(2))),
                () -> assertEquals(List.of(false, false, false, true, false, true, true), reopened.week(DAY)),
                () -> assertEquals(Optional.empty(), reopened.best(DAY.minusDays(2))));
    }
}
