package controller;

import model.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import view.Assets;
import view.GamePanel;
import view.SetupPanel;

import java.time.Clock;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.SplittableRandom;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests of the controllers of the admin's test mode (NFR-30), in a data folder of their own:
 * <ul>
 *     <li>the setup screen builds a test game only for the logged-in admin;</li>
 *     <li>the test panel appears only next to a test game, passes the admin's choices to the game, explains a choice
 *         the game refuses, and stops working once the admin logs out.</li>
 * </ul>
 */
class TestModeControllersTest {

    private static final List<Player.Setup> PLAYERS = List.of(new Player.Setup("Islam", Player.Color.PRESETS.get(0)),
            new Player.Setup("Rami", Player.Color.PRESETS.get(2)));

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
     * Only a game in which every player is a computer opponent counts as a game that the people just watch.
     */
    @Test
    void aGameOfComputersOnlyIsWatched() {
        Player.Setup person = new Player.Setup("Dana", Player.Color.PRESETS.get(0));
        Player.Setup first = new Player.Setup("CPU 1", Player.Color.PRESETS.get(0), ComputerPlayer.Skill.EASY);
        Player.Setup second = new Player.Setup("CPU 2", Player.Color.PRESETS.get(2), ComputerPlayer.Skill.HARD);
        assertTrue(SetupController.onlyComputers(List.of(first, second)));
        assertFalse(SetupController.onlyComputers(List.of(person, second)));
        assertFalse(SetupController.onlyComputers(PLAYERS));
        assertFalse(SetupController.onlyComputers(List.of()));
    }

    /**
     * The match is built for the chosen way to play; two teams are refused without four players.
     */
    @Test
    void theMatchIsBuiltForTheChosenMode() {
        SetupController setup = SetupController.instance();
        assertEquals(Game.Mode.CLASSIC, setup.createGame(Game.Level.EASY, PLAYERS).mode());
        assertEquals(Game.Mode.ELIMINATION, setup.createGame(Game.Level.EASY, Game.Mode.ELIMINATION, PLAYERS).mode());
        assertThrows(IllegalArgumentException.class,
                () -> setup.createGame(Game.Level.EASY, Game.Mode.TEAMS, PLAYERS));
        List<Player.Setup> four = List.of(new Player.Setup("Lea", Player.Color.PRESETS.get(7)),
                new Player.Setup("Dana", Player.Color.PRESETS.get(2)),
                new Player.Setup("Omar", Player.Color.PRESETS.get(4)),
                new Player.Setup("Rami", Player.Color.PRESETS.get(5)));
        Game teams = setup.createGame(Game.Level.EASY, Game.Mode.TEAMS, four);
        assertEquals(Game.Mode.TEAMS, teams.mode());
        assertEquals(teams.team(teams.players().get(0)), teams.team(teams.players().get(2)));
    }

    /**
     * A guest never gets a test game, even if one is asked for.
     */
    @Test
    void guestGetsANormalGame() {
        ControllerTestData.logOut();
        SetupController setup = SetupController.instance();
        setup.open(true);
        assertFalse(setup.isTestMode());
        assertFalse(setup.createGame(Game.Level.MEDIUM, PLAYERS).isTestGame());
    }

    /**
     * The admin's Test &amp; Debug Game builds a test game.
     */
    @Test
    void adminTestGame() {
        ControllerTestData.logIn();
        SetupController setup = SetupController.instance();
        setup.open(true);
        assertTrue(setup.isTestMode());
        Game game = setup.createGame(Game.Level.HARD, PLAYERS);
        assertTrue(game.isTestGame());
        assertEquals(Game.Level.HARD, game.level());
    }

    /**
     * The admin's Normal Game is a real game.
     */
    @Test
    void adminNormalGame() {
        ControllerTestData.logIn();
        SetupController setup = SetupController.instance();
        setup.open();
        assertFalse(setup.isTestMode());
        assertFalse(setup.createGame(Game.Level.EASY, PLAYERS).isTestGame());
    }

    /**
     * If the admin logged out before Start Game, the game is a normal one.
     */
    @Test
    void logoutBeforeStartGivesANormalGame() {
        ControllerTestData.logIn();
        SetupController.instance().open(true);
        ControllerTestData.logOut();
        assertFalse(SetupController.instance().createGame(Game.Level.MEDIUM, PLAYERS).isTestGame());
    }

    /**
     * Invalid players are refused before any game is built.
     */
    @Test
    void invalidPlayersAreRefused() {
        SetupController.instance().open();
        assertThrows(IllegalArgumentException.class, () -> SetupController.instance().createGame(Game.Level.EASY,
                List.of(new Player.Setup("", Player.Color.PRESETS.get(0)),
                        new Player.Setup("Rami", Player.Color.PRESETS.get(2)))));
    }

    /**
     * Choosing a test game as a guest does nothing.
     */
    @Test
    void guestCannotOpenTheTestSetup() {
        ControllerTestData.logOut();
        SetupController.instance().open();
        TestModeController.instance().openSetup();
        assertFalse(SetupController.instance().isTestMode());
    }

    /**
     * A normal game gets no test panel; a test game gets one, until it is left.
     */
    @Test
    void testPanelOnlyNextToATestGame() {
        ControllerTestData.logIn();
        GamePanel screen = new GamePanel();
        TestModeController controller = TestModeController.instance();
        Game normal = new Game(Game.Level.EASY, Board.build(Game.Level.EASY, new SplittableRandom(1)), PLAYERS,
                () -> Dice.Roll.stepOnly(1), new SplittableRandom(2), Clock.systemUTC());
        controller.attach(screen, normal);
        assertNull(controller.panel());
        SetupController.instance().open(true);
        Game test = SetupController.instance().createGame(Game.Level.MEDIUM, PLAYERS);
        controller.attach(screen, test);
        assertNotNull(controller.panel());
        controller.detach();
        assertNull(controller.panel());
    }

    /**
     * The panel's choices reach the test game: the next roll, a panther's square, a question of a difficulty and
     * topic, and a surprise.
     */
    @Test
    void choicesReachTheTestGame() {
        ControllerTestData.logIn();
        SetupController.instance().open(true);
        Game game = SetupController.instance().createGame(Game.Level.MEDIUM, PLAYERS);
        TestModeController controller = TestModeController.instance();
        controller.attach(new GamePanel(), game);
        assertTrue(controller.nextRollChosen(6, 3));
        assertEquals(new Dice.Roll(6, 3), game.testControls().chosenRoll().orElseThrow());
        Piece piece = game.currentPlayer().pieces().get(0);
        assertTrue(controller.placeChosen(piece, 10));
        assertEquals(10, piece.progress());
        assertTrue(controller.questionChosen(Game.Level.HARD, Question.Topic.QUALITY_ASSURANCE));
        Question asked = game.question().orElseThrow();
        assertEquals(Game.Level.HARD, asked.level());
        assertEquals(Question.Topic.QUALITY_ASSURANCE, asked.topic());

        Game other = SetupController.instance().createGame(Game.Level.MEDIUM, PLAYERS);
        controller.attach(new GamePanel(), other);
        assertTrue(controller.placeChosen(other.currentPlayer().pieces().get(0), 7));
        assertTrue(controller.surpriseChosen(Surprise.LOSE_NEXT_TURN));
        assertEquals(Surprise.LOSE_NEXT_TURN, other.surprise().orElseThrow().surprise());
    }

    /**
     * Ending a test game now finishes it, and the controls stop once the game is over.
     */
    @Test
    void finishEndsTheGame() {
        ControllerTestData.logIn();
        SetupController.instance().open(true);
        Game game = SetupController.instance().createGame(Game.Level.EASY, PLAYERS);
        TestModeController controller = TestModeController.instance();
        controller.attach(new GamePanel(), game);
        assertTrue(controller.finishChosen());
        assertTrue(game.isOver());
        assertFalse(controller.nextRollChosen(1, 0));
    }

    /**
     * A choice the game refuses changes nothing, and the controller has the panel explain it.
     */
    @Test
    void refusedChoiceIsExplainedInThePanel() {
        ControllerTestData.logIn();
        SetupController.instance().open(true);
        Game game = SetupController.instance().createGame(Game.Level.MEDIUM, PLAYERS);
        TestModeController controller = TestModeController.instance();
        controller.attach(new GamePanel(), game);
        assertFalse(controller.nextRollChosen(7, 1), "the step die has no 7");
        assertTrue(game.testControls().chosenRoll().isEmpty());
        assertTrue(ControllerTestData.shows(controller.panel(), Assets.Texts.get("test.refused")));
    }

    /**
     * MOVE for a panther of a player who is not on turn is refused, and the panel says whose turn it is.
     */
    @Test
    void moveOutOfTurnIsExplainedInThePanel() {
        ControllerTestData.logIn();
        SetupController.instance().open(true);
        Game game = SetupController.instance().createGame(Game.Level.MEDIUM, PLAYERS);
        TestModeController controller = TestModeController.instance();
        controller.attach(new GamePanel(), game);
        Player waiting = game.players().stream().filter(p -> p != game.currentPlayer()).findFirst().orElseThrow();
        Piece piece = waiting.pieces().get(0);
        assertTrue(controller.placeChosen(piece, 5));
        assertFalse(controller.moveChosen(piece, 2));
        assertEquals(5, piece.progress());
        assertTrue(ControllerTestData.shows(controller.panel(), Assets.Texts.get("test.moveTurnOnly",
                game.currentPlayer().name())));
    }

    /**
     * Once the admin logged out, the panel's choices are refused.
     */
    @Test
    void controlsStopAfterLogout() {
        ControllerTestData.logIn();
        SetupController.instance().open(true);
        Game game = SetupController.instance().createGame(Game.Level.MEDIUM, PLAYERS);
        TestModeController controller = TestModeController.instance();
        controller.attach(new GamePanel(), game);
        ControllerTestData.logOut();
        assertFalse(controller.nextRollChosen(6, 3));
        assertTrue(game.testControls().chosenRoll().isEmpty());
    }

    /**
     * Without a test game on screen there is nothing to control.
     */
    @Test
    void nothingToControlWithoutATestGame() {
        ControllerTestData.logIn();
        TestModeController.instance().detach();
        assertFalse(TestModeController.instance().finishChosen());
    }

    /**
     * A test game asks only questions the bank has: the game's own questions cover every difficulty and topic.
     */
    @Test
    void bankHasEveryDifficultyAndTopic() {
        Question.Deck deck = QuestionBank.instance().newDeck(new SplittableRandom(4));
        for (Game.Level level : Game.Level.values()) {
            for (Question.Topic topic : Question.Topic.values()) {
                assertDoesNotThrow(() -> deck.next(level, topic), level + " " + topic);
            }
        }
        assertThrows(NoSuchElementException.class,
                () -> new Question.Deck(List.of(), new SplittableRandom(1)).next(Game.Level.EASY, Question.Topic.MVC));
    }
}
