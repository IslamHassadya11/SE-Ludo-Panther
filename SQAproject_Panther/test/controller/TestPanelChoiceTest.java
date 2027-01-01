package controller;

import controller.TestModeController.TestChoice;
import model.*;
import model.Game.TestControls.Outcome;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import view.Assets;
import view.GamePanel;
import view.SetupPanel;
import view.TestPanel;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests of the Template Method pattern (NFR-21) of the admin's test mode: every choice of the test panel is carried out
 * with the same steps in the same order, a choice is never passed to the game without a running test game and a
 * logged-in admin, and a choice that is not allowed or that the game refuses is explained in the panel.
 */
class TestPanelChoiceTest {

    private static final List<Player.Setup> PLAYERS = List.of(new Player.Setup("Islam", Player.Color.PRESETS.get(0)),
            new Player.Setup("Rami", Player.Color.PRESETS.get(2)));

    /**
     * A choice that records its steps; it can be told not to be allowed, or to be refused by the game.
     */
    private static final class Recorder extends TestChoice {

        final List<String> steps = new ArrayList<>();
        private final boolean allowed;
        private final Outcome answer;

        Recorder(boolean allowed, Outcome answer) {
            this.allowed = allowed;
            this.answer = answer;
        }

        @Override
        protected boolean isAllowed(Game game, TestPanel panel) {
            steps.add("isAllowed");
            return allowed;
        }

        @Override
        protected Outcome apply(Game game) {
            steps.add("apply");
            return answer;
        }

        @Override
        protected void explainRefusal(TestPanel panel, Outcome refusal) {
            steps.add("explainRefusal");
            super.explainRefusal(panel, refusal);
        }
    }

    private Game game;
    private TestPanel panel;

    @BeforeAll
    static void data() {
        ControllerTestData.prepare();
        SetupController.instance().setScreen(new SetupPanel());
    }

    @AfterEach
    void cleanUp() {
        TestModeController.instance().detach();
        ControllerTestData.logOut();
    }

    /**
     * Starts a test game of the logged-in admin with its test panel.
     */
    private void startTestGame() {
        Assets.Texts.setLanguage(Assets.Texts.Language.ENGLISH);
        ControllerTestData.logIn();
        SetupController.instance().open(true);
        game = SetupController.instance().createGame(Game.Level.MEDIUM, PLAYERS);
        TestModeController.instance().attach(new GamePanel(), game);
        panel = TestModeController.instance().panel();
    }

    /**
     * Carries out a choice for the test game on screen, its panel and the admin account of the tests.
     */
    private boolean carryOut(TestChoice choice) {
        return choice.carryOut(game, panel, AdminController.instance().admin());
    }

    /**
     * An accepted choice: first the check whether it is allowed, then the choice itself, and nothing to explain.
     */
    @Test
    void acceptedChoiceRunsItsStepsInOrder() {
        startTestGame();
        Recorder choice = new Recorder(true, Outcome.DONE);
        assertTrue(carryOut(choice));
        assertEquals(List.of("isAllowed", "apply"), choice.steps);
    }

    /**
     * A choice that is not allowed now is never passed to the game.
     */
    @Test
    void choiceThatIsNotAllowedIsNotApplied() {
        startTestGame();
        Recorder choice = new Recorder(false, Outcome.DONE);
        assertFalse(carryOut(choice));
        assertEquals(List.of("isAllowed"), choice.steps);
    }

    /**
     * Whatever way the game refuses a choice, the refusal is explained in the panel, and the answer is "not accepted".
     */
    @Test
    void refusedChoiceIsExplained() {
        for (Outcome refusal : List.of(Outcome.NOT_NOW, Outcome.DOES_NOT_FIT, Outcome.NO_PANTHER_ON_BOARD,
                Outcome.NO_SUCH_QUESTION)) {
            startTestGame();
            Recorder choice = new Recorder(true, refusal);
            assertFalse(carryOut(choice));
            assertEquals(List.of("isAllowed", "apply", "explainRefusal"), choice.steps);
            assertTrue(ControllerTestData.shows(panel, Assets.Texts.get("test.refused")));
            cleanUp();
        }
    }

    /**
     * Without a running test game, or once the admin logged out, no step of a choice runs.
     */
    @Test
    void nothingRunsWithoutATestGameAndTheAdmin() {
        Recorder noGame = new Recorder(true, Outcome.DONE);
        ControllerTestData.logIn();
        assertFalse(noGame.carryOut(null, null, AdminController.instance().admin()));
        assertTrue(noGame.steps.isEmpty());

        startTestGame();
        Game normal = new Game(Game.Level.EASY, Board.build(Game.Level.EASY, new java.util.SplittableRandom(1)),
                PLAYERS, () -> Dice.Roll.stepOnly(1), new java.util.SplittableRandom(2), java.time.Clock.systemUTC());
        Recorder normalGame = new Recorder(true, Outcome.DONE);
        assertFalse(normalGame.carryOut(normal, panel, AdminController.instance().admin()),
                "a normal game has no test choices");
        assertTrue(normalGame.steps.isEmpty());

        ControllerTestData.logOut();
        Recorder loggedOut = new Recorder(true, Outcome.DONE);
        assertFalse(carryOut(loggedOut));
        assertTrue(loggedOut.steps.isEmpty());
        assertTrue(ControllerTestData.shows(panel, Assets.Texts.get("test.refused")));

        ControllerTestData.logIn();
        game.testControls().finishNow();
        Recorder gameOver = new Recorder(true, Outcome.DONE);
        assertFalse(carryOut(gameOver));
        assertTrue(gameOver.steps.isEmpty());
    }

    /**
     * MOVE uses the hook: for a panther of a player who is not on turn the game is not asked, and the panel says whose
     * turn it is. PUT has no such check.
     */
    @Test
    void moveIsAllowedOnlyForThePlayerOnTurn() {
        startTestGame();
        Player waiting = game.players().stream().filter(p -> p != game.currentPlayer()).findFirst().orElseThrow();
        Piece piece = waiting.pieces().get(0);
        assertTrue(carryOut(new TestChoice.Place(piece, 5)));
        assertFalse(carryOut(new TestChoice.MovePanther(piece, 2)));
        assertEquals(5, piece.progress());
        assertTrue(ControllerTestData.shows(panel, Assets.Texts.get("test.moveTurnOnly", game.currentPlayer().name())));

        Piece own = game.currentPlayer().pieces().get(0);
        assertTrue(carryOut(new TestChoice.Place(own, 5)));
        assertTrue(carryOut(new TestChoice.MovePanther(own, 2)));
        assertEquals(7, own.progress());
    }

    /**
     * The choices reach the game: a question of a difficulty and topic, a surprise, and the end of the game.
     */
    @Test
    void choicesReachTheGame() {
        startTestGame();
        Piece piece = game.currentPlayer().pieces().get(0);
        assertTrue(carryOut(new TestChoice.Place(piece, 10)));
        assertTrue(carryOut(new TestChoice.AskQuestion(Game.Level.HARD, Question.Topic.MVC)));
        assertEquals(Question.Topic.MVC, game.question().orElseThrow().topic());
        assertFalse(carryOut(new TestChoice.ShowSurprise(Surprise.EXTRA_ROLL)),
                "no surprise while a question is open");
        assertTrue(ControllerTestData.shows(panel, Assets.Texts.get("test.refused")));

        startTestGame();
        assertTrue(carryOut(new TestChoice.Finish()));
        assertTrue(game.isOver());
    }

    /**
     * ASK uses the hook of the explanation: when the bank has no such question, the panel names the difficulty and the
     * topic instead of the general explanation.
     */
    @Test
    void missingQuestionHasItsOwnExplanation() {
        startTestGame();
        TestChoice.AskQuestion ask = new TestChoice.AskQuestion(Game.Level.HARD, Question.Topic.AGILE);
        ask.explainRefusal(panel, Outcome.NO_SUCH_QUESTION);
        assertTrue(ControllerTestData.shows(panel, Assets.Texts.get("test.noQuestion",
                Assets.Texts.level(Game.Level.HARD), Assets.Texts.topic(Question.Topic.AGILE))));
        ask.explainRefusal(panel, Outcome.NOT_NOW);
        assertTrue(ControllerTestData.shows(panel, Assets.Texts.get("test.refused")));
    }
}
