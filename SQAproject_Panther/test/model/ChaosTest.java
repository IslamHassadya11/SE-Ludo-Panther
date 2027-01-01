package model;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.Clock;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests of the Chaos match: an event comes with every third round and rules that round only, each event changes the one
 * rule it names, a match without Chaos has none, and a saved match keeps the choice.
 */
class ChaosTest {

    @TempDir
    Path folder;

    private final List<Game.Level> asked = new ArrayList<>();

    /**
     * A test game of two players; the levels of the questions it asks are kept in {@link #asked}.
     */
    private Game game(Game.Level level, boolean chaos) {
        Board board = Board.build(level, new SplittableRandom(42));
        List<Player.Setup> setups = new ArrayList<>();
        for (Board.Seat seat : Board.Seat.forPlayers(2)) {
            setups.add(new Player.Setup("P " + seat.ordinal(), GameFixtures.colorFor(seat)));
        }
        SplittableRandom rng = new SplittableRandom(3);
        Game game = Game.testGame(level, board, setups, Dice.forLevel(level, rng),
                new Dice.Boosted(rng, Dice.ULTRA_BOOST_FACES),
                questionLevel -> {
                    asked.add(questionLevel);
                    return new Question(asked.size(), "Which MVC part reacts to the player?",
                            List.of("Model", "View", "Controller", "Router"), 2, "The Controller.", questionLevel,
                            Question.Topic.MVC);
                }, () -> Surprise.BACK_THREE, new SplittableRandom(9), Clock.systemUTC());
        game.setChaos(chaos);
        return game;
    }

    /**
     * Passes the turn: with every panther in its castle a roll of 1 moves nothing.
     */
    private static void passTurn(Game game) {
        game.testControls().setNextRoll(1, game.level().hasMultiplierDie() ? 2 : 0);
        game.roll();
        game.acknowledgeNotice();
    }

    /**
     * An event comes every few rounds, in a round the match draws: the first in one of the rounds 2 to 4, each next
     * one 2 to 4 rounds after the last. It rules that round only, never comes twice in a row, and Easy never rests a
     * Boost die it does not have. A match without Chaos has no events.
     */
    @Test
    void anEventComesEveryFewRounds() {
        Game game = game(Game.Level.EASY, true);
        List<Integer> startedIn = new ArrayList<>();
        List<Game.Chaos> events = new ArrayList<>();
        List<Integer> endedIn = new ArrayList<>();
        Map<Integer, Optional<Game.Chaos>> ruling = new TreeMap<>();
        game.addListener(new Game.Listener() {
            @Override
            public void chaosStarted(Game.Chaos event, int round) {
                startedIn.add(round);
                events.add(event);
            }

            @Override
            public void chaosEnded() {
                endedIn.add(game.round());
            }
        });
        while (game.round() < 40) {
            ruling.putIfAbsent(game.round(), game.chaos());
            passTurn(game);
        }
        Game plain = game(Game.Level.EASY, false);
        int[] plainEvents = {0};
        plain.addListener(new Game.Listener() {
            @Override
            public void chaosStarted(Game.Chaos event, int round) {
                plainEvents[0]++;
            }
        });
        while (plain.round() < 10) {
            passTurn(plain);
        }
        boolean twiceInARow = false;
        for (int i = 1; i < events.size(); i++) {
            twiceInARow |= events.get(i) == events.get(i - 1);
        }
        boolean repeated = twiceInARow;
        boolean inRange = true;
        java.util.Set<Integer> gaps = new HashSet<>();
        for (int i = 1; i < startedIn.size(); i++) {
            int gap = startedIn.get(i) - startedIn.get(i - 1);
            inRange &= gap >= Game.CHAOS_GAP_MIN && gap <= Game.CHAOS_GAP_MAX;
            gaps.add(gap);
        }
        boolean gapsInRange = inRange;
        boolean differentGaps = gaps.size() > 1;
        assertAll(
                () -> assertTrue(startedIn.get(0) >= 2 && startedIn.get(0) <= 4, "the first event: " + startedIn),
                () -> assertTrue(gapsInRange, "2 to 4 rounds between two events: " + startedIn),
                () -> assertTrue(differentGaps, "the rounds are drawn, not fixed: " + startedIn),
                () -> assertEquals(startedIn.get(0) + 1, endedIn.get(0), "the round after an event has none"),
                () -> assertTrue(ruling.get(1).isEmpty(), "no event in the first round"),
                () -> assertEquals(Optional.of(events.get(0)), ruling.get(startedIn.get(0))),
                () -> assertFalse(repeated, "the same event does not come twice in a row"),
                () -> assertFalse(events.contains(Game.Chaos.STEP_DIE_ONLY), "Easy has no Boost die to rest"),
                () -> assertTrue(new HashSet<>(events).size() >= 3, "different events come up"),
                () -> assertTrue(game.hasChaos()),
                () -> assertFalse(plain.hasChaos()),
                () -> assertEquals(0, plainEvents[0]),
                () -> assertTrue(plain.chaos().isEmpty()));
    }

    /**
     * Double dice: the roll counts twice. Step die only: the Boost die rests and the step die alone counts.
     */
    @Test
    void doubleDiceAndStepDieOnlyChangeHowFarARollGoes() {
        Game normal = game(Game.Level.MEDIUM, true);
        Piece plainPiece = normal.currentPlayer().pieces().get(0);
        int from = GameFixtures.regularIndexFrom(plainPiece, 3);
        normal.testControls().placePiece(plainPiece, from);
        normal.testControls().setNextRoll(2, 2);
        normal.roll();
        int plainTarget = normal.legalMoves().get(0).to();

        Game doubled = game(Game.Level.MEDIUM, true);
        Piece doubledPiece = doubled.currentPlayer().pieces().get(0);
        doubled.testControls().placePiece(doubledPiece, from);
        doubled.rule(Game.Chaos.DOUBLE_DICE);
        doubled.testControls().setNextRoll(2, 2);
        doubled.roll();
        int doubledTarget = doubled.legalMoves().get(0).to();

        Game resting = game(Game.Level.MEDIUM, true);
        Piece restingPiece = resting.currentPlayer().pieces().get(0);
        resting.testControls().placePiece(restingPiece, from);
        resting.rule(Game.Chaos.STEP_DIE_ONLY);
        resting.testControls().setNextRoll(2, Game.Level.MEDIUM.multiplierDieFaces());
        Dice.Roll rested = resting.roll();
        int restingTarget = resting.legalMoves().get(0).to();
        assertAll(
                () -> assertEquals(from + 2, plainTarget, "2 on the step die and 2 on the Boost die: 2 steps"),
                () -> assertEquals(from + 4, doubledTarget, "Double dice: the same roll goes 4"),
                () -> assertFalse(rested.hasMultiplier(), "the Boost die rests"),
                () -> assertEquals(2, rested.step()),
                () -> assertEquals(from + 2, restingTarget, "only the step die counts, whatever the Boost die shows"));
    }

    /**
     * Peace round: a panther that stops on a lone opponent does not eat it. Without the event it does.
     */
    @Test
    void nobodyIsEatenInAPeaceRound() {
        List<Integer> eaten = new ArrayList<>();
        for (boolean peace : new boolean[]{true, false}) {
            Game game = game(Game.Level.MEDIUM, true);
            Piece mover = game.currentPlayer().pieces().get(0);
            Piece victim = game.players().get(1).pieces().get(0);
            int target = GameFixtures.regularIndexFrom(mover, 8);
            game.testControls().placePiece(mover, target - 2);
            GameFixtures.place(victim, mover.path().get(target));
            game.rule(peace ? Game.Chaos.PEACE_ROUND : null);
            game.testControls().setNextRoll(2, 2);
            game.roll();
            Move.Result result = game.move(mover);
            eaten.add(result.captured().size());
            eaten.add(victim.isInCastle() ? 1 : 0);
        }
        assertEquals(List.of(0, 0, 1, 1), eaten, "peace: nobody eaten and the victim stays; otherwise it is eaten");
    }

    /**
     * Hard questions only: a question square of another level asks a Hard question. Lucky stars: stopping on a star
     * square gives the same player another roll.
     */
    @Test
    void hardQuestionsAndLuckyStars() {
        Game game = game(Game.Level.MEDIUM, true);
        Piece piece = game.currentPlayer().pieces().get(0);
        int square = -1;
        for (int i = 3; i < piece.path().size(); i++) {
            if (piece.path().get(i) instanceof QuestionSquare q && q.questionLevel() != Game.Level.HARD) {
                square = i;
                break;
            }
        }
        int questionAt = square;
        game.testControls().placePiece(piece, questionAt - 1);
        game.rule(Game.Chaos.HARD_QUESTIONS);
        game.testControls().setNextRoll(1, 2);
        game.roll();
        game.move(piece);

        List<Object> stars = new ArrayList<>();
        for (boolean lucky : new boolean[]{true, false}) {
            Game match = game(Game.Level.MEDIUM, true);
            Player player = match.currentPlayer();
            Piece walker = player.pieces().get(0);
            int star = -1;
            for (int i = 3; i < walker.path().size() - 8; i++) {
                if (walker.path().get(i).type() == Square.Type.STAR) {
                    star = i;
                    break;
                }
            }
            match.testControls().placePiece(walker, star - 1);
            match.rule(lucky ? Game.Chaos.LUCKY_STARS : null);
            match.testControls().setNextRoll(1, 2);
            match.roll();
            match.move(walker);
            stars.add(match.phase());
            stars.add(match.currentPlayer() == player);
        }
        assertAll(
                () -> assertTrue(questionAt > 0, "the path has a question square that is not Hard"),
                () -> assertEquals(Game.Phase.AWAITING_ANSWER, game.phase()),
                () -> assertEquals(Game.Level.HARD, game.question().orElseThrow().level(),
                        "the question square asks a Hard question"),
                () -> assertEquals(List.of(Game.Phase.AWAITING_ROLL, true, Game.Phase.AWAITING_ROLL, false), stars,
                        "a star gives another roll only in a Lucky stars round"));
    }

    /**
     * A saved Chaos match is still a Chaos match when it is opened again, with the same event ruling.
     */
    @Test
    void aSavedMatchKeepsItsChaos() {
        List<Player.Setup> players = List.of(new Player.Setup("Dana", Player.Color.PRESETS.get(0)),
                new Player.Setup("Omar", Player.Color.PRESETS.get(1)));
        Game game = SavedGame.newGame(Game.Level.MEDIUM, Game.Mode.CLASSIC, false, true, players,
                QuestionBank.startingQuestions());
        Game plain = SavedGame.newGame(Game.Level.MEDIUM, Game.Mode.CLASSIC, players, QuestionBank.startingQuestions());
        // Play on until an event rules the round.
        int guard = 0;
        while (game.chaos().isEmpty() && guard++ < 400) {
            switch (game.phase()) {
                case AWAITING_ROLL -> game.roll();
                case AWAITING_MOVE -> game.move(game.legalMoves().get(0).piece());
                case AWAITING_ANSWER -> game.answer(0);
                case SHOWING_ANSWER -> game.continueAfterAnswer();
                case SHOWING_SURPRISE -> game.acknowledgeSurprise();
                case CHOOSING_VICTIM -> game.chooseVictim(game.victimChoices().iterator().next());
                case SHOWING_NOTICE -> game.acknowledgeNotice();
                default -> guard = 1000;
            }
        }
        Path file = folder.resolve("chaos.panther");
        assertTrue(SavedGame.save(game, file));
        Game opened = SavedGame.open(file).orElseThrow().rebuild();
        assertAll(
                () -> assertTrue(game.hasChaos()),
                () -> assertFalse(plain.hasChaos(), "a new match has no chaos unless it is asked for"),
                () -> assertTrue(game.chaos().isPresent(), "an event came up while playing"),
                () -> assertTrue(opened.hasChaos()),
                () -> assertEquals(game.chaos(), opened.chaos(), "the opened match is ruled by the same event"),
                () -> assertEquals(game.round(), opened.round()));
    }
}
