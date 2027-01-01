package model;

import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests of the admin's test mode (NFR-30): only a test game has test controls; each control checks its input and works
 * only while the game waits for a roll; and of the music's tension, which grows as panthers reach home.
 */
class TestModeTest {

    private static final Question QUESTION = new Question(1, "Which MVC part holds the rules?",
            List.of("Model", "View", "Controller", "Router"), 0, "The Model.", Game.Level.MEDIUM, Question.Topic.MVC,
            List.of("", "The View only shows.", "The Controller passes input.", "A router is not part of MVC."));

    /**
     * A test game of a level, with real dice behind the chosen rolls.
     */
    private static Game testGame(Game.Level level) {
        Board board = Board.build(level, new SplittableRandom(42));
        List<Player.Setup> setups = new ArrayList<>();
        for (Board.Seat seat : Board.Seat.forPlayers(2)) {
            setups.add(new Player.Setup("P " + seat.ordinal(), GameFixtures.colorFor(seat)));
        }
        SplittableRandom rng = new SplittableRandom(7);
        return Game.testGame(level, board, setups, Dice.forLevel(level, rng),
                new Dice.Boosted(rng, Dice.ULTRA_BOOST_FACES), difficulty -> QUESTION, () -> Surprise.BACK_THREE,
                GameFixtures.FIRST_IN_ORDER, Clock.systemUTC());
    }

    /**
     * A normal game has no test controls; nobody can change it by hand.
     */
    @Test
    void aSquareOfTheTrackCanBecomeAnotherKind() {
        Game game = testGame(Game.Level.MEDIUM);
        Square plain = game.board().sharedTrack().stream().filter(s -> s.type() == Square.Type.REGULAR)
                .findFirst().orElseThrow();
        Board.Seat seat = game.players().get(0).seat();
        int onPath = game.board().pathFor(seat).indexOf(plain);
        assertEquals(Game.TestControls.Outcome.DONE,
                game.testControls().changeSquare(plain, Square.Type.QUESTION, Game.Level.HARD));
        Square changed = game.board().sharedTrack().stream()
                .filter(s -> s.position().equals(plain.position())).findFirst().orElseThrow();
        assertEquals(Square.Type.QUESTION, changed.type());
        assertEquals(Game.Level.HARD, changed.questionLevel());
        assertEquals(plain.id(), changed.id());
        // The panthers walk the changed square, and the board view knows it must be drawn again.
        assertSame(changed, game.players().get(0).pieces().get(0).path().get(onPath));
        assertTrue(game.board().squares().contains(changed));
        assertEquals(1, game.board().changes());
    }

    @Test
    void startSquaresAndArrowsKeepTheirKind() {
        Game game = testGame(Game.Level.MEDIUM);
        for (Square fixed : game.board().sharedTrack()) {
            if (fixed.type() == Square.Type.START || fixed.type() == Square.Type.ARROW) {
                assertEquals(Game.TestControls.Outcome.DOES_NOT_FIT,
                        game.testControls().changeSquare(fixed, Square.Type.STAR, null));
            }
        }
        Square plain = game.board().sharedTrack().stream().filter(s -> s.type() == Square.Type.REGULAR)
                .findFirst().orElseThrow();
        assertEquals(Game.TestControls.Outcome.DOES_NOT_FIT,
                game.testControls().changeSquare(plain, Square.Type.START, null));
        assertEquals(Game.TestControls.Outcome.DOES_NOT_FIT,
                game.testControls().changeSquare(plain, Square.Type.QUESTION, null));
        assertEquals(0, game.board().changes());
    }

    @Test
    void anEasyBoardTakesNoQuestionOrSurpriseSquares() {
        Game game = testGame(Game.Level.EASY);
        Square plain = game.board().sharedTrack().stream().filter(s -> s.type() == Square.Type.REGULAR)
                .findFirst().orElseThrow();
        assertEquals(Game.TestControls.Outcome.DOES_NOT_FIT,
                game.testControls().changeSquare(plain, Square.Type.SURPRISE, null));
        assertEquals(Game.TestControls.Outcome.DONE, game.testControls().changeSquare(plain, Square.Type.STAR, null));
    }

    @Test
    void normalGameHasNoTestControls() {
        Game game = GameFixtures.game(new ScriptedDice(), Board.Seat.TOP_LEFT, Board.Seat.BOTTOM_RIGHT);
        assertFalse(game.isTestGame());
        assertFalse(game.state().isTestGame());
        assertThrows(IllegalStateException.class, game::testControls);
    }

    /**
     * The chosen roll is used once; after it the real dice roll again.
     */
    @Test
    void chosenRollIsUsedOnce() {
        Game game = testGame(Game.Level.MEDIUM);
        assertTrue(game.isTestGame());
        game.testControls().setNextRoll(6, 3);
        assertEquals(new Dice.Roll(6, 3), game.testControls().chosenRoll().orElseThrow());
        assertEquals(new Dice.Roll(6, 3), game.roll());
        assertTrue(game.testControls().chosenRoll().isEmpty());
    }

    /**
     * A roll must fit the dice of the level: 1–6 on the step die, 1–3 on Boost, 1–6 on UltraBoost, none on Easy.
     */
    @Test
    void chosenRollMustFitTheDice() {
        Game easy = testGame(Game.Level.EASY);
        easy.testControls().setNextRoll(1, 0);
        assertEquals(Game.TestControls.Outcome.DOES_NOT_FIT, easy.testControls().setNextRoll(4, 2));
        assertEquals(Game.TestControls.Outcome.DOES_NOT_FIT, easy.testControls().setNextRoll(0, 0));
        assertEquals(Game.TestControls.Outcome.DOES_NOT_FIT, easy.testControls().setNextRoll(7, 0));
        Game medium = testGame(Game.Level.MEDIUM);
        medium.testControls().setNextRoll(6, 1);
        assertEquals(Game.TestControls.Outcome.DOES_NOT_FIT, medium.testControls().setNextRoll(6, 4));
        assertEquals(Game.TestControls.Outcome.DOES_NOT_FIT, medium.testControls().setNextRoll(6, 0));
        Game hard = testGame(Game.Level.HARD);
        hard.testControls().setNextRoll(2, 6);
        assertEquals(Game.TestControls.Outcome.DOES_NOT_FIT, hard.testControls().setNextRoll(2, 7));
    }

    /**
     * A panther can be put on any square before its home square, or back in its castle, but not on the home square.
     */
    @Test
    void panthersCanBePutOnTheirPath() {
        Game game = testGame(Game.Level.EASY);
        Piece piece = game.currentPlayer().pieces().get(0);
        List<String> heard = new ArrayList<>();
        game.addListener(new Game.Listener() {
            @Override
            public void testChanged() {
                heard.add("changed");
            }
        });
        game.testControls().placePiece(piece, 10);
        assertEquals(10, piece.progress());
        game.testControls().placePiece(piece, piece.lastIndex() - 1);
        assertEquals(piece.lastIndex() - 1, piece.progress());
        game.testControls().placePiece(piece, Piece.IN_CASTLE);
        assertTrue(piece.isInCastle());
        assertEquals(Game.TestControls.Outcome.DOES_NOT_FIT, game.testControls().placePiece(piece, piece.lastIndex()));
        assertEquals(Game.TestControls.Outcome.DOES_NOT_FIT, game.testControls().placePiece(piece, -2));
        assertEquals(3, heard.size(), "the screens are told to draw the board again");
    }

    /**
     * MOVE is a real move of a panther of the current player that is on the board; any other panther, and a move of
     * no squares, changes nothing.
     */
    @Test
    void moveNeedsAPantherOfTheCurrentPlayerOnTheBoard() {
        Game game = testGame(Game.Level.MEDIUM);
        Piece own = game.currentPlayer().pieces().get(0);
        assertEquals(Game.TestControls.Outcome.DOES_NOT_FIT, game.testControls().movePiece(own, 2), "in its castle");
        game.testControls().placePiece(own, 5);
        Player waiting = game.players().stream().filter(p -> p != game.currentPlayer()).findFirst().orElseThrow();
        Piece theirs = waiting.pieces().get(0);
        game.testControls().placePiece(theirs, 5);
        assertEquals(Game.TestControls.Outcome.DOES_NOT_FIT, game.testControls().movePiece(theirs, 2));
        assertEquals(Game.TestControls.Outcome.DOES_NOT_FIT, game.testControls().movePiece(own, 0));
        assertEquals(5, own.progress());
        assertEquals(5, theirs.progress());
        assertEquals(Game.TestControls.Outcome.DONE, game.testControls().movePiece(own, 2));
        assertEquals(7, own.progress());
    }

    /**
     * The controls work only while the game waits for a roll.
     */
    @Test
    void controlsWaitForARoll() {
        Game game = testGame(Game.Level.MEDIUM);
        Piece piece = game.currentPlayer().pieces().get(0);
        game.testControls().placePiece(piece, 10);
        game.testControls().askQuestion(Game.Level.HARD);
        assertAll(
                () -> assertEquals(Game.Phase.AWAITING_ANSWER, game.phase()),
                () -> assertEquals(Game.TestControls.Outcome.NOT_NOW, game.testControls().placePiece(piece, 5)),
                () -> assertEquals(Game.TestControls.Outcome.NOT_NOW, game.testControls().movePiece(piece, 2)),
                () -> assertEquals(Game.TestControls.Outcome.NOT_NOW, game.testControls().askQuestion(Game.Level.EASY)),
                () -> assertEquals(Game.TestControls.Outcome.NOT_NOW,
                        game.testControls().drawSurprise(Surprise.EXTRA_ROLL)),
                () -> assertEquals(Game.TestControls.Outcome.NOT_NOW, game.testControls().finishNow()),
                () -> assertEquals(10, piece.progress(), "a refused choice changes nothing"),
                () -> assertEquals(Game.Phase.AWAITING_ANSWER, game.phase()));
    }

    /**
     * A question or surprise needs a panther of the current player on the board.
     */
    @Test
    void questionsAndSurprisesNeedAPantherOnTheBoard() {
        Game game = testGame(Game.Level.MEDIUM);
        assertEquals(Game.TestControls.Outcome.NO_PANTHER_ON_BOARD, game.testControls().askQuestion(Game.Level.EASY));
        assertEquals(Game.TestControls.Outcome.NO_PANTHER_ON_BOARD,
                game.testControls().drawSurprise(Surprise.EXTRA_ROLL));
        assertEquals(Game.Phase.AWAITING_ROLL, game.phase());
    }

    /**
     * A chosen surprise is about the panther of the current player that is furthest on.
     */
    @Test
    void aChosenSurpriseIsAboutThePantherFurthestOn() {
        Game game = testGame(Game.Level.MEDIUM);
        List<Piece> pieces = game.currentPlayer().pieces();
        game.testControls().placePiece(pieces.get(0), 5);
        game.testControls().placePiece(pieces.get(1), 9);
        game.testControls().drawSurprise(Surprise.EXTRA_ROLL);
        assertEquals(pieces.get(1), game.surprise().orElseThrow().piece());
        assertEquals(Surprise.EXTRA_ROLL, game.surprise().orElseThrow().surprise());
        game.acknowledgeSurprise();
        assertTrue(game.nextRollIsBonus());
    }

    /**
     * The multiplier die of the next roll is the level's die (none on Easy).
     */
    @Test
    void nextRollUsesTheDieOfTheLevel() {
        assertEquals(0, testGame(Game.Level.EASY).nextRollMultiplierFaces());
        assertEquals(Game.Level.MEDIUM.multiplierDieFaces(), testGame(Game.Level.MEDIUM).nextRollMultiplierFaces());
        assertEquals(Game.Level.HARD.multiplierDieFaces(), testGame(Game.Level.HARD).nextRollMultiplierFaces());
    }

    /**
     * A surprise extra roll uses the UltraBoost die (FR-53).
     */
    @Test
    void aSurpriseExtraRollUsesTheUltraBoostDie() {
        Game game = testGame(Game.Level.MEDIUM);
        game.testControls().placePiece(game.currentPlayer().pieces().get(0), 5);
        game.testControls().drawSurprise(Surprise.EXTRA_ROLL);
        game.acknowledgeSurprise();
        assertEquals(Dice.ULTRA_BOOST_FACES, game.nextRollMultiplierFaces());
        assertEquals(Dice.ULTRA_BOOST_NAME, Game.Level.HARD.multiplierDieName());
    }

    /**
     * A question of any difficulty can be asked; a wrong answer moves the panther back by that difficulty's steps.
     */
    @Test
    void askedQuestionPlaysByTheRules() {
        Game game = testGame(Game.Level.MEDIUM);
        Piece piece = game.currentPlayer().pieces().get(0);
        int start = GameFixtures.regularIndexFrom(piece, 20);
        while (piece.path().get(start - 1).type() != Square.Type.REGULAR
                || piece.path().get(start - 2).type() != Square.Type.REGULAR) {
            start = GameFixtures.regularIndexFrom(piece, start + 1);
        }
        game.testControls().placePiece(piece, start);
        game.testControls().askQuestion(Game.Level.MEDIUM);
        assertFalse(game.answer(1).wasCorrect());
        game.continueAfterAnswer();
        assertEquals(start - 2, piece.progress());
    }

    /**
     * Ending the game now ranks the players by how far their panthers got.
     */
    @Test
    void finishNowRanksByDistance() {
        Game game = testGame(Game.Level.EASY);
        Player first = game.players().get(0);
        Player second = game.players().get(1);
        game.testControls().placePiece(second.pieces().get(0), 30);
        game.testControls().placePiece(first.pieces().get(0), 3);
        game.testControls().finishNow();
        assertTrue(game.isOver());
        assertFalse(game.wasQuitEarly());
        assertEquals(List.of(second, first), game.ranking());
    }

    /**
     * The music's tension: 0 at the start, 1 once a panther is home, 2 once a player has three home.
     */
    @Test
    void tensionGrowsAsPanthersReachHome() {
        Game game = GameFixtures.game(new ScriptedDice(), Board.Seat.TOP_LEFT, Board.Seat.BOTTOM_RIGHT);
        Player player = game.players().get(0);
        assertEquals(0, game.tension());
        player.pieces().get(0).setProgress(player.pieces().get(0).lastIndex());
        assertEquals(1, game.tension());
        player.pieces().get(1).setProgress(player.pieces().get(1).lastIndex());
        assertEquals(1, game.tension());
        player.pieces().get(2).setProgress(player.pieces().get(2).lastIndex());
        assertEquals(2, game.tension());
        assertEquals(2, game.state().tension());
    }
}
